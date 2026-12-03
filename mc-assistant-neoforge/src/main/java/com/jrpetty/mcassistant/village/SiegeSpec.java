package com.jrpetty.mcassistant.village;

import java.util.Locale;

/**
 * [siege] The siege engines and their shot, as numbers: how each is aimed (its two controls and their limits), what speed
 * and pitch those give the shot, where on the engine the shot leaves it, how long the crew takes to wind it, how many hands
 * it wants, how far off its mark a shot strays, how hard each shot strikes and how wide. Plain Java, so the unit tests can
 * walk every engine's whole range (BallisticsTest); the engine in the world (entity/siege) reads it all from here.
 */
public final class SiegeSpec {

    private SiegeSpec() {}

    /** What a shot is. */
    public enum Ammo {
        /** A dressed stone ball: heavy, slow to lose its speed, smashes a wide hole. */
        STONE("stone", 0.995, 10.0, 2.6, 18.0, false),
        /** A ballista's iron-headed bolt: little for a wall, but it goes through whatever stands in its way. */
        BOLT("bolt", 0.99, 2.5, 0.9, 26.0, false),
        /** An iron ball fired by powder: the hardest-hitting of all. */
        CANNONBALL("cannonball", 0.997, 13.0, 2.4, 22.0, false),
        /** A clay pot of oil and pitch, alight: little for stone, fire for everything round where it breaks. */
        FIRE_POT("fire pot", 0.993, 3.0, 1.6, 8.0, true);

        public final String word;
        /** The share of its speed the air leaves it a tick. */
        public final double drag;
        /** Its strike on the blocks where it lands (block damage points at the heart of it), and how wide (blocks). */
        public final double power, radius;
        /** The harm it does a body it strikes square. */
        public final double harm;
        /** Does it set things alight? */
        public final boolean fire;

        Ammo(String word, double drag, double power, double radius, double harm, boolean fire) {
            this.word = word;
            this.drag = drag;
            this.power = power;
            this.radius = radius;
            this.harm = harm;
            this.fire = fire;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Ammo of(int i) {
            return i >= 0 && i < values().length ? values()[i] : STONE;
        }
    }

    /** One of an engine's two controls on the aim screen: what it is called, its unit, its limits and step. */
    public record Control(String name, String unit, double min, double max, double step, double start) {
        /** Kept within its limits (any value between: an engine is aimed finer than its screen's steps). */
        public double clamp(double x) {
            return Math.max(min, Math.min(max, x));
        }

        /** To the nearest of its steps (the screen's buttons). */
        public double snap(double x) {
            double c = clamp(x);
            return Math.round((c - min) / step) * step + min;
        }
    }

    /** The engines. */
    public enum Engine {
        TREBUCHET("Trebuchet", 4, 175, 0.45, 1.0, 15.8, 4.3, 200,
            new Control("Counterweight", "kg", Ballistics.CW_MIN, Ballistics.CW_MAX, 50, 4700),
            new Control("Sling", "m", Ballistics.SLING_MIN, Ballistics.SLING_MAX, 0.25, 3.5)),
        MANGONEL("Mangonel", 3, 95, 0.9, 0.6, 2.3, 0.8, 115,
            new Control("Elevation", "°", 25, 60, 1, 45),
            new Control("Torsion", "turns", 1, Ballistics.TORSION_MAX, 1, 8)),
        BALLISTA("Ballista", 2, 80, 0.25, 1.0, 1.75, 1.75, 75,
            new Control("Elevation", "°", -2, 7, 0.25, 4),
            new Control("Draw", "clicks", 1, Ballistics.DRAW_MAX, 1, 3)),
        CANNON("Cannon", 3, 180, 0.35, 1.0, 0.95, 1.1, 150,
            new Control("Elevation", "°", 0, 45, 0.5, 20),
            new Control("Charge", "measures", 1, Ballistics.CHARGE_MAX, 1, 2)),
        RAM("Battering Ram", 4, 40, 0, 0, 0, 0, 175,
            new Control("-", "", 0, 0, 1, 0), new Control("-", "", 0, 0, 1, 0));

        public final String title;
        /** The hands it wants (fewer work it slower and wider of the mark). */
        public final int crew;
        /** Ticks a full crew of middling skill takes to wind (and load) it, about (the drill's own steps are SiegeLoading's). */
        public final int reload;
        /** Its own play, in degrees (one standard deviation), with no skill to steady it. */
        public final double spread;
        /** How hard its shot strikes, as a share of the shot's own power (a mangonel's stone is lighter than a trebuchet's). */
        public final double impact;
        /** Where the shot leaves it: so high over its feet, so far forward of its middle. */
        public final double muzzleUp, muzzleForward;
        /** What it can take before it falls apart (hit points). */
        public final float health;
        public final Control a, b;

        Engine(String title, int crew, int reload, double spread, double impact, double muzzleUp, double muzzleForward, float health,
               Control a, Control b) {
            this.title = title;
            this.crew = crew;
            this.reload = reload;
            this.spread = spread;
            this.impact = impact;
            this.muzzleUp = muzzleUp;
            this.muzzleForward = muzzleForward;
            this.health = health;
            this.a = a;
            this.b = b;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Engine of(int i) {
            return i >= 0 && i < values().length ? values()[i] : TREBUCHET;
        }

        /** [tow] Blocks a tick it is hauled by hand on a lead (a trebuchet barely creeps; a ballista or a ram goes at a walk's half). */
        public double handPull() {
            return switch (this) {
                case TREBUCHET -> 0.045;
                case MANGONEL -> 0.08;
                case BALLISTA -> 0.11;
                case CANNON -> 0.09;
                case RAM -> 0.1;
            };
        }

        /** [tow] The horses it wants in its traces (a trebuchet two; the rest one). */
        public int horses() {
            return this == TREBUCHET ? 2 : 1;
        }

        /**
         * [tow] Blocks a tick it is hauled with this many horses (none: by hand): each horse half again its hand pull for
         * every one it wants, three at the most, so one horse draws a mangonel two and a half times a man's pull and a
         * trebuchet one and three quarters, two horses the trebuchet two and a half.
         */
        public double pull(int horses) {
            int n = Math.max(0, Math.min(3, horses));
            return handPull() * (1.0 + 1.5 * n / horses());
        }

        /** [tow] Ticks its crew takes to set it up again where it was set down (its feet chocked, its frame levelled) before it may shoot. */
        public int setTicks() {
            return switch (this) {
                case TREBUCHET -> 100;
                case MANGONEL, CANNON -> 50;
                case BALLISTA -> 30;
                case RAM -> 10;
            };
        }

        /** Does it throw (all but the ram)? */
        public boolean throwsShot() {
            return this != RAM;
        }

        /** The shot it takes. */
        public boolean takes(Ammo ammo) {
            return switch (this) {
                case TREBUCHET, MANGONEL -> ammo == Ammo.STONE || ammo == Ammo.FIRE_POT;
                case BALLISTA -> ammo == Ammo.BOLT;
                case CANNON -> ammo == Ammo.CANNONBALL;
                case RAM -> false;
            };
        }

        /** The shot it is loaded with when nobody says (the first it takes). */
        public Ammo usual() {
            return switch (this) {
                case BALLISTA -> Ammo.BOLT;
                case CANNON -> Ammo.CANNONBALL;
                default -> Ammo.STONE;
            };
        }

        /** The shot's speed (blocks a tick) for these settings of its two controls. */
        public double speed(double a, double b) {
            return switch (this) {
                case TREBUCHET -> Ballistics.trebuchetSpeed(a, b);
                case MANGONEL -> Ballistics.mangonelSpeed(b);
                case BALLISTA -> Ballistics.ballistaSpeed(b);
                case CANNON -> Ballistics.cannonSpeed(b);
                case RAM -> 0;
            };
        }

        /** The shot's pitch (degrees above the level) for these settings. */
        public double pitch(double a, double b) {
            return switch (this) {
                case TREBUCHET -> Ballistics.trebuchetRelease(b);
                case MANGONEL, BALLISTA, CANNON -> this.a.clamp(a);
                case RAM -> 0;
            };
        }

        /** The air its shot flies through, by what it is (no wind). */
        public Ballistics.Air air(Ammo ammo) {
            return Ballistics.Air.still(ammo.drag);
        }

        /** How far the shot goes over level ground, for these settings (the ground at the engine's feet). */
        public double range(double a, double b, Ammo ammo) {
            return Ballistics.range(speed(a, b), pitch(a, b), muzzleUp, air(ammo));
        }

        /** The nearest and the furthest it can put a shot down on level ground, over every setting of its controls. */
        public double[] reach(Ammo ammo) {
            double lo = Double.MAX_VALUE, hi = 0;
            for (int i = 0; i <= 12; i++) {
                double x = this.a.min + (this.a.max - this.a.min) * i / 12.0;
                for (int j = 0; j <= 6; j++) {
                    double y = this.b.min + (this.b.max - this.b.min) * j / 6.0;
                    double r = range(x, y, ammo);
                    if (Double.isNaN(r)) continue;
                    lo = Math.min(lo, r);
                    hi = Math.max(hi, r);
                }
            }
            return new double[]{ lo, hi };
        }

        /**
         * The settings that put a shot down {@code distance} off and {@code drop} below the muzzle, or null when it is out of
         * reach: the trebuchet by its counterweight at the sling it has; a mangonel by its elevation at its torsion (wound up
         * a turn at a time if short); the ballista by its elevation at its draw (drawn harder if short); the cannon by its
         * elevation at its charge (more powder if short), always the low arc but for the mangonel.
         */
        public double[] solve(double distance, double drop, Ammo ammo, double a0, double b0) {
            Ballistics.Air air = air(ammo);
            switch (this) {
                case TREBUCHET -> {
                    // The sling it has first, then a step longer and shorter by turns, till a counterweight reaches.
                    for (int n = 0; n <= 2 * Math.round((b.max - b.min) / b.step); n++) {
                        double s = b.clamp(b0 + (n % 2 == 0 ? 1 : -1) * Math.ceil(n / 2.0) * b.step);
                        double pitch = pitch(0, s);
                        double lo = Ballistics.trebuchetSpeed(a.min, s), hi = Ballistics.trebuchetSpeed(a.max, s);
                        double v = Ballistics.speedFor(pitch, distance, drop, air, hi);
                        if (Double.isNaN(v) || v < lo * 0.999) continue;
                        // Speed from counterweight: v ∝ √M, so M = Mmin·(v/vmin)².
                        double m = a.min * (v / lo) * (v / lo);
                        return new double[]{ Math.max(a.min, Math.min(a.max, m)), s };
                    }
                    return null;
                }
                case RAM -> {
                    return null;
                }
                default -> {
                    double start = b.clamp(b0);
                    for (double power = start; power <= b.max + 1e-9; power += b.step) {
                        double p = Ballistics.pitchFor(speed(0, power), distance, drop, air, this == MANGONEL);
                        if (!Double.isNaN(p) && p >= a.min - 1e-6 && p <= a.max + 1e-6) return new double[]{ p, power };
                    }
                    for (double power = start - b.step; power >= b.min - 1e-9; power -= b.step) {
                        double p = Ballistics.pitchFor(speed(0, power), distance, drop, air, this == MANGONEL);
                        if (!Double.isNaN(p) && p >= a.min - 1e-6 && p <= a.max + 1e-6) return new double[]{ p, power };
                    }
                    return null;
                }
            }
        }
    }

    // ------------------------------------------------------------------ the blocks

    /**
     * How much a block takes before it breaks (damage points), by its hardness and blast resistance and what it is made of:
     * wood a little, stone a good deal, a gate more than its planks would say (it is barred and braced); obsidian, bedrock and
     * anything as strong (resistance 600 and up, or unbreakable) never: {@link Double#POSITIVE_INFINITY}.
     */
    public static double blockHealth(float hardness, float resistance, boolean wood, boolean stone, boolean gate, boolean soft) {
        if (hardness < 0 || resistance >= 600) return Double.POSITIVE_INFINITY;
        if (soft) return 0.5 + hardness * 2;
        double hp = 2.0 + resistance * 1.2 + hardness;
        if (wood) hp *= 0.4;
        else if (stone) hp *= 2.0;
        if (gate) hp *= 4.0;
        return hp;
    }

    /** The damage a shot of this power and radius does a block {@code d} blocks from where it struck (none past the radius). */
    public static double strike(double power, double radius, double d) {
        if (d >= radius) return 0;
        double f = d / radius;
        return power * (1.0 - f * f);
    }
}
