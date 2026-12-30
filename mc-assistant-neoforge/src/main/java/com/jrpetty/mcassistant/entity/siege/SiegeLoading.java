package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.UUID;

/**
 * [siege] Loading an engine, a step at a time, as the real thing was served. Every engine has its own drill:
 * <ul>
 * <li><b>Cannon:</b> swab the bore (the last shot's smoke puffs out), ladle in the charge, a wad, the ball, ram it all home
 *     (the rammer in and out), run the gun out on its trucks (it rolled back from the last shot), prime the touch-hole, lay
 *     the gun with its wedge, and fire with the linstock.</li>
 * <li><b>Trebuchet:</b> wind the arm down at the winch (the counterweight rising, the ratchet clicking), hook the trigger,
 *     lay a stone in the sling, lay the sling in its trough; pull the pin.</li>
 * <li><b>Mangonel:</b> twist the skein at the windlass (the arm going down under the strain), latch the arm, load the cup.</li>
 * <li><b>Ballista:</b> span the bow at its windlass (the arms bending, the string drawing back), lay a bolt in the groove.</li>
 * </ul>
 * Each step is work (hand-ticks), done by the hands at its place: its folk crew walk there and do it where everybody can see
 * (SiegeCrews), a player does it by hand (right-click the engine with what the step wants, or hold right-click on a winch),
 * operator stand-ins too. A step takes so many hands at once; the hands over those get the next step ready beside it (the
 * next charge fetched, the stone carried up) when it can be got ready, so more crew is quicker and one alone is slow. Steps
 * go in their order: out of it, a player is told what comes first. Hands lost mid-way leave it half-loaded, where it is,
 * and it is kept so with the world.
 */
public final class SiegeLoading {

    private SiegeLoading() {}

    /** What a step wants in hand when a player does it (or out of the engine's own store, when its crew does). */
    public enum Need { HAND, SWAB, POWDER, WAD, SHOT }

    /** Where on the engine a player does it (only the cannon's muzzle and breech are told apart). */
    public enum Part { ANY, MUZZLE, BREECH }

    /** One step of a drill. */
    public enum Step {
        // ---- the cannon
        SWAB(Engine.CANNON, "Swab the bore", "swabbing out the bore", 50, 1, false, false, Part.MUZZLE, Need.SWAB, "sweep",
            new double[][]{ { 0.75, 2.05 } }),
        CHARGE(Engine.CANNON, "Ladle in the charge", "ladling in the charge", 30, 1, true, false, Part.MUZZLE, Need.POWDER, "pour",
            new double[][]{ { -0.75, 2.05 } }),
        WAD(Engine.CANNON, "Push in a wad", "pushing in the wad", 15, 1, false, false, Part.MUZZLE, Need.WAD, "stock",
            new double[][]{ { 0.75, 2.05 } }),
        BALL(Engine.CANNON, "Load the ball", "rolling in the ball", 25, 1, true, false, Part.MUZZLE, Need.SHOT, "hand_over",
            new double[][]{ { -0.75, 2.05 } }),
        RAM_HOME(Engine.CANNON, "Ram it home", "ramming it home", 45, 2, false, false, Part.MUZZLE, Need.HAND, "thrust",
            new double[][]{ { 0.75, 2.15 }, { -0.75, 2.05 } }),
        RUN_OUT(Engine.CANNON, "Run the gun out", "running the gun out", 60, 3, false, true, Part.ANY, Need.HAND, "thrust",
            new double[][]{ { 0.95, -0.6 }, { -0.95, -0.6 }, { 0.0, -2.0 } }),
        PRIME(Engine.CANNON, "Prime the touch-hole", "priming the touch-hole", 15, 1, false, false, Part.BREECH, Need.POWDER, "fuse",
            new double[][]{ { 0.55, -0.85 } }),
        LAY(Engine.CANNON, "Lay the gun", "laying the gun with the wedge", 30, 1, false, false, Part.BREECH, Need.HAND, "tinker",
            new double[][]{ { 0.0, -1.95 } }),
        // ---- the trebuchet
        WIND_ARM(Engine.TREBUCHET, "Wind the arm down", "winding the arm down", 420, 4, false, true, Part.ANY, Need.HAND, "row",
            new double[][]{ { -1.95, -2.45 }, { 1.95, -2.45 }, { -1.95, -3.2 }, { 1.95, -3.2 } }),
        HOOK(Engine.TREBUCHET, "Hook the trigger", "hooking the trigger", 15, 1, false, false, Part.ANY, Need.HAND, "hammer",
            new double[][]{ { 0.75, -5.0 } }),
        LOAD_SLING(Engine.TREBUCHET, "Lay a stone in the sling", "laying a stone in the sling", 35, 2, true, false, Part.ANY, Need.SHOT, "carry",
            new double[][]{ { 0.95, -5.9 }, { -0.95, -5.9 } }),
        LAY_SLING(Engine.TREBUCHET, "Lay the sling in its trough", "laying the sling in its trough", 20, 1, false, false, Part.ANY, Need.HAND, "build",
            new double[][]{ { -0.9, -4.6 } }),
        // ---- the mangonel
        TWIST(Engine.MANGONEL, "Twist the skein", "twisting the skein", 150, 3, false, true, Part.ANY, Need.HAND, "row",
            new double[][]{ { 0.95, -1.7 }, { -0.95, -1.7 }, { 0.0, -2.35 } }),
        LATCH(Engine.MANGONEL, "Latch the arm", "latching the arm down", 12, 1, false, false, Part.ANY, Need.HAND, "hammer",
            new double[][]{ { 0.85, -0.9 } }),
        LOAD_CUP(Engine.MANGONEL, "Load the cup", "loading the cup", 24, 1, true, false, Part.ANY, Need.SHOT, "carry",
            new double[][]{ { -0.8, -2.9 } }),
        // ---- the ballista
        SPAN(Engine.BALLISTA, "Span the bow", "spanning the bow", 110, 2, false, true, Part.ANY, Need.HAND, "row",
            new double[][]{ { -0.65, -2.05 }, { 0.65, -2.05 } }),
        NOCK(Engine.BALLISTA, "Lay a bolt in the groove", "laying a bolt in the groove", 20, 1, true, false, Part.ANY, Need.SHOT, "carry",
            new double[][]{ { 0.7, -0.45 } });

        public final Engine engine;
        /** What the step is (the aim screen's line, the refusal's "first"), and what doing it is (the status line). */
        public final String label, doing;
        /** Its work in hand-ticks, the most hands it takes at once. */
        public final int work, most;
        /** Can extra hands get it ready while the step before it is done (the charge fetched, the stone carried up)? */
        public final boolean prep;
        /** Done by turning a winch (or putting a shoulder to it): a player holds right-click. */
        public final boolean crank;
        public final Part part;
        public final Need need;
        /** The crew's motion at it (FolkAction), and where they stand to do it (right, forward of its middle, as it faces). */
        public final String act;
        public final double[][] spots;

        Step(Engine engine, String label, String doing, int work, int most, boolean prep, boolean crank, Part part, Need need, String act, double[][] spots) {
            this.engine = engine;
            this.label = label;
            this.doing = doing;
            this.work = work;
            this.most = most;
            this.prep = prep;
            this.crank = crank;
            this.part = part;
            this.need = need;
            this.act = act;
            this.spots = spots;
        }

        public static Step of(int i) {
            Step[] s = values();
            return i >= 0 && i < s.length ? s[i] : null;
        }

        /** Does this step wind the engine's spring (its arm or string shown by its progress)? */
        public boolean winds() {
            return this == WIND_ARM || this == TWIST || this == SPAN;
        }

        /** What a player needs for it, in words. */
        public String needWords(Engine k) {
            return switch (need) {
                case HAND -> crank ? "hold right-click on it with an empty hand" : "an empty hand";
                case SWAB -> "a water bucket or a sponge";
                case POWDER -> "gunpowder (or the keg's)";
                case WAD -> "paper, wool or an empty hand (tow from its box)";
                case SHOT -> "a " + k.usual().word + " (or one off its pile)";
            };
        }
    }

    private static final Step[] CANNON = { Step.SWAB, Step.CHARGE, Step.WAD, Step.BALL, Step.RAM_HOME, Step.RUN_OUT, Step.PRIME, Step.LAY };
    private static final Step[] TREBUCHET = { Step.WIND_ARM, Step.HOOK, Step.LOAD_SLING, Step.LAY_SLING };
    private static final Step[] MANGONEL = { Step.TWIST, Step.LATCH, Step.LOAD_CUP };
    private static final Step[] BALLISTA = { Step.SPAN, Step.NOCK };
    private static final Step[] NONE = {};

    /** The engine's drill, in order. */
    public static Step[] cycle(Engine k) {
        return switch (k) {
            case CANNON -> CANNON;
            case TREBUCHET -> TREBUCHET;
            case MANGONEL -> MANGONEL;
            case BALLISTA -> BALLISTA;
            case RAM -> NONE;
        };
    }

    /** Where it is in its drill: its index (the drill's length once it is done). */
    static int index(SiegeEngineEntity e) {
        Step s = e.step();
        Step[] c = cycle(e.kind());
        if (s == null) return e.state() == SiegeEngineEntity.State.READY ? c.length : 0;
        for (int i = 0; i < c.length; i++) if (c[i] == s) return i;
        return 0;
    }

    /** Is this step of its drill done (the step it is at is later, or it is loaded and ready, or firing)? For drawing too. */
    public static boolean past(SiegeEngineEntity e, Step s) {
        SiegeEngineEntity.State st = e.state();
        if (st == SiegeEngineEntity.State.READY || st == SiegeEngineEntity.State.FIRING) return true;
        if (st != SiegeEngineEntity.State.WINDING) return false;
        Step now = e.step();
        if (now == null) return false;
        Step[] c = cycle(e.kind());
        int a = -1, b = -1;
        for (int i = 0; i < c.length; i++) {
            if (c[i] == now) a = i;
            if (c[i] == s) b = i;
        }
        return a > b && b >= 0;
    }

    /** How far through this step it is for drawing: 0 before it, its progress at it, 1 past it. */
    public static float through(SiegeEngineEntity e, Step s, float pt) {
        if (e.step() == s && e.state() == SiegeEngineEntity.State.WINDING) return e.stepShown(pt);
        return past(e, s) ? 1.0F : 0.0F;
    }

    /** The step after this one in its drill, or null (the last). */
    @Nullable
    public static Step after(Engine k, @Nullable Step s) {
        Step[] c = cycle(k);
        if (s == null) return c.length == 0 ? null : c[0];
        for (int i = 0; i < c.length - 1; i++) if (c[i] == s) return c[i + 1];
        return null;
    }

    /** A hand's work in a tick at its skill (0 to 1): a green hand a little under a tick's worth, a practised one over. */
    static double perHand(double skill) {
        return 0.75 + 0.5 * skill;
    }

    // ------------------------------------------------------------------ begun, and a tick of it

    /** The drill begun from the top (it was idle, or has just fired and settled). */
    static void begin(SiegeEngineEntity e) {
        Step[] c = cycle(e.kind());
        if (c.length == 0) return;
        e.setState(SiegeEngineEntity.State.WINDING);
        if (e.step() == null) {
            e.setStep(c[0]);
            e.setStepProgress(0.0F);
            e.pre = 0;
            e.took = false;
        }
        e.status = "Loading: " + c[index(e)].label.toLowerCase(Locale.ROOT) + ".";
    }

    /**
     * A tick of loading: the hands at the step's place work it (folk at its spots, a player at its winch or with what it
     * wants, operator stand-ins), the hands over get the next step ready, and done it goes on to the next. Done with the
     * last, it is ready.
     */
    static void tick(ServerLevel level, SiegeEngineEntity e) {
        Step s = e.step();
        if (s == null) {
            finish(level, e);
            return;
        }
        long now = level.getGameTime();
        // Nothing to run out: the gun stands where it fires (never fired since it was put up).
        if (s == Step.RUN_OUT && e.back() <= 0.001F) {
            complete(level, e, s);
            return;
        }
        int[] folk = SiegeCrews.atWork(e);
        int staged = e.stagedHands > 0 && now < e.stagedUntil ? e.stagedHands : 0;
        int players = 0;
        for (var en : e.cranks.entrySet()) if (now - en.getValue() <= CRANK_HOLD) players++;
        if (s.crank) for (UUID u : e.players.keySet()) if (!e.cranks.containsKey(u)) players++;
        if (e.handWorker != null && !s.crank) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(e.handWorker);
            if (p != null && p.level() == level && p.distanceToSqr(e) < HAND_NEAR * HAND_NEAR && e.handStep == s) players++;
            else e.handWorker = null;
        }
        int hands = Math.min(s.most, folk[0] + staged + players);
        int spare = Math.max(0, folk[1] + Math.max(0, folk[0] + staged + players - s.most));
        if (hands <= 0) {
            if (now % 40 == 0) e.status = half(e, s);
            return;
        }
        // What the step uses comes out of the engine's own store as it is begun (a player by hand brought his own).
        if (!e.took && !take(level, e, s)) return;
        double skill = SiegeEngines.skill(level, e);
        float was = e.stepProgress();
        float p = (float) Math.min(1.0, was + hands * perHand(skill) / s.work);
        e.setStepProgress(p);
        if (s.winds()) e.setWind(p);
        if (s == Step.RUN_OUT) e.setBack(Math.max(0.0F, 1.0F - p));
        Step next = after(e.kind(), s);
        if (next != null && next.prep && spare > 0 && e.pre < PREP_MOST) e.pre = (float) Math.min(PREP_MOST, e.pre + Math.min(spare, next.most) * perHand(skill) / next.work);
        effects(level, e, s, was, p, now);
        if (now % 20 == 0) e.status = capital(s.doing) + " (" + Math.round(p * 100) + "%)" + (hands < s.most ? ", " + hands + " of " + s.most + " hands" : "") + ".";
        if (p >= 1.0F) complete(level, e, s);
    }

    /** The most the next step may be got ready beforehand (the rest wants its own place). */
    static final float PREP_MOST = 0.6F;
    /** A player's turn of the winch counts this long (held right-click repeats every four ticks); a hand within so far. */
    static final int CRANK_HOLD = 6;
    static final double HAND_NEAR = 5.0;

    /** Half-loaded, its hands gone: where it stands. */
    static String half(SiegeEngineEntity e, Step s) {
        int i = index(e);
        String done = i == 0 ? "" : " (" + cycle(e.kind())[i - 1].label.toLowerCase(Locale.ROOT) + ": done)";
        return "Half-loaded" + done + ": " + s.label.toLowerCase(Locale.ROOT) + " " + Math.round(e.stepProgress() * 100) + "%, waiting for hands.";
    }

    /** What the step uses, out of the engine's own store (its pile, its keg). False (and the status) if there is none. */
    static boolean take(ServerLevel level, SiegeEngineEntity e, Step s) {
        switch (s.need) {
            case POWDER -> {
                int n = s == Step.CHARGE ? charge(e) : 1;
                if (e.powder < n) {
                    e.status = "No powder for " + (s == Step.CHARGE ? "a charge of " + n : "the touch-hole") + " (" + e.powder + " in the keg): waiting.";
                    return false;
                }
                e.powder -= n;
                if (s == Step.CHARGE) e.charged = n;
                e.syncPile();
            }
            case SHOT -> {
                Ammo a = pick(e);
                if (a == null) {
                    e.status = "No " + e.kind().usual().word + " on its pile: waiting for shot.";
                    return false;
                }
                e.pile[a.ordinal()]--;
                e.loadingShot = a;
                e.syncPile();
            }
            default -> { }
        }
        e.took = true;
        return true;
    }

    /** The shot it loads next off its pile, or null. */
    @Nullable
    static Ammo pick(SiegeEngineEntity e) {
        // [siege408] A town's thrower with fire pots by it: against an engine of the enemy's they go first (timber burns), at a wall
        // one in four, over it and in among the men behind.
        if (e.town != null && e.player == null && e.kind().takes(Ammo.FIRE_POT) && e.pile[Ammo.FIRE_POT.ordinal()] > 0
            && (e.targetEntity != null || e.shots % 4 == 3)) return Ammo.FIRE_POT;
        if (e.pile[e.next.ordinal()] > 0 && e.kind().takes(e.next)) return e.next;
        for (Ammo x : Ammo.values()) if (e.kind().takes(x) && e.pile[x.ordinal()] > 0) return x;
        return null;
    }

    /** The cannon's charge (measures of powder), as it is laid. */
    static int charge(SiegeEngineEntity e) {
        return Math.max(1, (int) Math.round(e.controlB()));
    }

    /** A step done: what it leaves (the shot in, the charge in), and on to the next. */
    static void complete(ServerLevel level, SiegeEngineEntity e, Step s) {
        switch (s) {
            case BALL, LOAD_SLING, LOAD_CUP, NOCK -> {
                e.setLoaded(e.loadingShot != null ? e.loadingShot : e.kind().usual());
                e.loadingShot = null;
                SiegeEngines.loadedSound(level, e);
            }
            case RUN_OUT -> e.setBack(0.0F);
            case WIND_ARM, TWIST, SPAN -> {
                e.setWind(1.0F);
                if (s == Step.WIND_ARM) level.playSound(null, e.getX(), e.getY() + 2, e.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.0F, 0.6F);
            }
            case HOOK, LATCH -> level.playSound(null, e.getX(), e.getY() + 1, e.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.7F);
            default -> { }
        }
        e.took = false;
        e.handWorker = null;
        e.handStep = null;
        Step next = after(e.kind(), s);
        if (next == null) {
            finish(level, e);
            return;
        }
        e.setStep(next);
        e.setStepProgress(Math.min(e.pre, 0.99F));
        e.pre = 0;
        e.status = capital(next.label) + "...";
    }

    /** The drill done: ready to fire. */
    static void finish(ServerLevel level, SiegeEngineEntity e) {
        e.setStep(null);
        e.setStepProgress(0.0F);
        e.setState(SiegeEngineEntity.State.READY);
        e.status = switch (e.kind()) {
            case CANNON -> "Primed and laid. Ready to fire (the linstock).";
            case TREBUCHET -> "Wound, hooked and loaded. Ready: pull the pin.";
            default -> "Loaded. Ready to loose.";
        };
    }

    /** After a shot, its drill to do again from the top (a cannon rolled back and must be run out again). */
    static void reset(SiegeEngineEntity e) {
        e.setStep(null);
        e.setStepProgress(0.0F);
        e.pre = 0;
        e.took = false;
        e.charged = 0;
        e.loadingShot = null;
        e.handWorker = null;
        e.handStep = null;
    }

    /** Tests and staging: the whole drill done at once, with this shot (an operator's or a test's, never a player's). */
    static void completeAll(SiegeEngineEntity e, Ammo a) {
        reset(e);
        e.setWind(1.0F);
        e.setBack(0.0F);
        e.setLoaded(a);
        if (e.kind() == Engine.CANNON) e.charged = charge(e);
        e.setState(SiegeEngineEntity.State.READY);
    }

    // ------------------------------------------------------------------ what it looks and sounds like

    static void effects(ServerLevel level, SiegeEngineEntity e, Step s, float was, float p, long now) {
        Vec3 m = e.muzzle();
        double x = e.getX(), y = e.getY(), z = e.getZ();
        switch (s) {
            case SWAB -> {
                if (now % 10 == 0) {
                    level.playSound(null, m.x, m.y, m.z, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.5F, 1.3F);
                    level.playSound(null, m.x, m.y, m.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4F, 1.2F);
                }
                if (now % 4 == 0) SiegeImpact.near(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, m.x, m.y, m.z, 1, 0.08, 0.05, 0.08, 0.02);
                if (now % 6 == 0) SiegeImpact.near(level, ParticleTypes.SMOKE, m.x, m.y, m.z, 4, 0.1, 0.1, 0.1, 0.02);
            }
            case CHARGE -> {
                if (now % 12 == 0) level.playSound(null, m.x, m.y, m.z, SoundEvents.SAND_PLACE, SoundSource.BLOCKS, 0.7F, 1.4F);
                if (now % 5 == 0) SiegeImpact.near(level, new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.GRAY_CONCRETE_POWDER.defaultBlockState()), m.x, m.y, m.z, 2, 0.1, 0.05, 0.1, 0);
            }
            case WAD -> {
                if (now % 8 == 0) level.playSound(null, m.x, m.y, m.z, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.7F, 1.0F);
            }
            case BALL -> {
                if (crossed(was, p, 0.5F)) level.playSound(null, m.x, m.y, m.z, SoundEvents.CHAIN_FALL, SoundSource.BLOCKS, 0.9F, 0.6F);
                if (crossed(was, p, 0.95F)) level.playSound(null, x, y + 1, z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.3F, 1.6F);
            }
            case RAM_HOME -> {
                // Three strokes of the rammer, each thudding home.
                for (float k : new float[]{ 0.3F, 0.63F, 0.96F }) if (crossed(was, p, k)) {
                    level.playSound(null, m.x, m.y, m.z, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 1.0F, 0.6F);
                    level.playSound(null, m.x, m.y, m.z, SoundEvents.SAND_STEP, SoundSource.BLOCKS, 0.9F, 0.6F);
                    SiegeImpact.near(level, ParticleTypes.SMOKE, m.x, m.y, m.z, 3, 0.05, 0.05, 0.05, 0.01);
                }
            }
            case RUN_OUT -> {
                if (now % 6 == 0) level.playSound(null, x, y, z, SoundEvents.WOOD_STEP, SoundSource.BLOCKS, 1.0F, 0.5F);
                if (now % 15 == 0) level.playSound(null, x, y, z, SoundEvents.MINECART_RIDING, SoundSource.BLOCKS, 0.25F, 0.5F);
            }
            case PRIME -> {
                if (now % 6 == 0) SiegeImpact.near(level, new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.BLACK_CONCRETE_POWDER.defaultBlockState()),
                    x, y + 1.2, z, 2, 0.05, 0.02, 0.05, 0);
                if (crossed(was, p, 0.5F)) level.playSound(null, x, y + 1, z, SoundEvents.SAND_HIT, SoundSource.BLOCKS, 0.6F, 1.6F);
            }
            case LAY -> {
                if (now % 7 == 0) level.playSound(null, x, y + 0.6, z, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.8F, 0.7F);
                if (crossed(was, p, 0.95F)) level.playSound(null, x, y + 0.6, z, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 0.6F);
            }
            case WIND_ARM -> {
                // The ratchet's pawl clicking over its teeth, the drum and the rope creaking, the weight's chains.
                if ((int) (was * 48) != (int) (p * 48)) level.playSound(null, x, y + 1, z, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 1.0F, 0.55F + p * 0.25F);
                if (now % 23 == 0) level.playSound(null, x, y + 4, z, SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.BLOCKS, 0.9F, 0.5F);
                if (now % 31 == 0) level.playSound(null, x, y + 2, z, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.8F, 0.6F);
            }
            case TWIST -> {
                if ((int) (was * 24) != (int) (p * 24)) level.playSound(null, x, y + 0.5, z, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.9F, 0.7F + p * 0.3F);
                if (now % 17 == 0) level.playSound(null, x, y + 0.5, z, SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.BLOCKS, 0.8F, 0.5F + p * 0.4F);
            }
            case SPAN -> {
                int clicks = Math.max(4, (int) Math.round(e.controlB()) * 2);
                if ((int) (was * clicks) != (int) (p * clicks)) level.playSound(null, x, y + 1.5, z, SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.BLOCKS, 0.9F, 1.4F);
                if (now % 14 == 0) level.playSound(null, x, y + 1.5, z, SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.BLOCKS, 0.6F, 0.8F + p * 0.4F);
            }
            case HOOK, LATCH -> {
                if (crossed(was, p, 0.5F)) level.playSound(null, x, y + 1, z, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.9F, 0.8F);
            }
            case LOAD_SLING, LOAD_CUP, NOCK -> {
                if (crossed(was, p, 0.8F)) level.playSound(null, x, y + 1, z, s == Step.NOCK ? SoundEvents.CROSSBOW_LOADING_END.value() : SoundEvents.STONE_PLACE,
                    SoundSource.BLOCKS, 1.0F, 0.7F);
            }
            case LAY_SLING -> {
                if (now % 9 == 0) level.playSound(null, x, y + 0.3, z, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 0.8F, 0.8F);
            }
        }
    }

    static boolean crossed(float was, float now, float at) {
        return was < at && now >= at;
    }

    // ------------------------------------------------------------------ a player by hand

    /**
     * A player right-clicks the engine ({@code local}: where on it, relative to its middle, null if not known): the step
     * done by hand if what is held is what it wants (and on the right part), else why not, in a word. True when handled.
     */
    static boolean hand(ServerPlayer p, SiegeEngineEntity e, InteractionHand hand, @Nullable Vec3 local) {
        ServerLevel level = p.serverLevel();
        ItemStack held = p.getItemInHand(hand);
        String no = byHand(level, e, p, held, local);
        if (no == null) return true;
        if (no.isEmpty()) return false;
        p.displayClientMessage(Component.literal(no).withStyle(ChatFormatting.RED), true);
        return true;
    }

    /**
     * The step by hand: null when done (or begun), "" when it is nothing to do with loading (the caller opens the aim screen),
     * else the refusal ("Ram the charge first").
     */
    @Nullable
    public static String byHand(ServerLevel level, SiegeEngineEntity e, ServerPlayer p, ItemStack held, @Nullable Vec3 local) {
        Engine k = e.kind();
        if (cycle(k).length == 0) return "";
        switch (e.state()) {
            case BUILDING -> { return "It is still being put together."; }
            case PACKING -> { return "It is being packed up."; }
            case FIRING -> { return "Stand clear: it is firing."; }
            case BROKEN -> { return "It is broken."; }
            case READY -> {
                if (k == Engine.CANNON && fireTool(held)) {
                    String why = SiegeEngines.fire(level, e, p);
                    return why == null ? null : capital(why) + ".";
                }
                if (held.isEmpty()) return "";
                return k == Engine.CANNON ? "It is loaded and primed: fire it with flint and steel or a torch at the touch-hole."
                    : "It is loaded: use it with an empty hand to aim and fire.";
            }
            case IDLE -> begin(e);
            default -> { }
        }
        if (e.state() != SiegeEngineEntity.State.WINDING) return "";
        Step s = e.step();
        if (s == null) return "";
        // On the right part of it: a cannon's bore is served at the muzzle, its touch-hole and wedge at the breech.
        if (local != null && k == Engine.CANNON && s.part != Part.ANY) {
            double r = Math.toRadians(e.getYRot());
            double fwd = local.x * -Math.sin(r) + local.z * Math.cos(r);
            if (s.part == Part.MUZZLE && fwd < 0.0) return capital(s.label) + " at the muzzle.";
            if (s.part == Part.BREECH && fwd > 0.3) return capital(s.label) + " at the breech.";
        }
        long now = level.getGameTime();
        if (s.crank) {
            if (!held.isEmpty()) return wrongItem(e, s, held);
            e.cranks.put(p.getUUID(), now);
            e.players.put(p.getUUID(), now);
            p.swing(InteractionHand.MAIN_HAND, true);
            p.displayClientMessage(Component.literal(capital(s.doing) + ": " + Math.round(e.stepProgress() * 100) + "% (hold right-click)").withStyle(ChatFormatting.GOLD), true);
            return null;
        }
        if (e.handWorker != null && e.handWorker.equals(p.getUUID()) && e.handStep == s) {
            p.displayClientMessage(Component.literal(capital(s.doing) + ": " + Math.round(e.stepProgress() * 100) + "%").withStyle(ChatFormatting.GOLD), true);
            return null;
        }
        // What it wants: out of the hand, else out of the engine's own store when that will do.
        boolean creative = p.getAbilities().instabuild;
        switch (s.need) {
            case HAND -> {
                if (!held.isEmpty()) return wrongItem(e, s, held);
            }
            case SWAB -> {
                if (!(held.is(Items.WATER_BUCKET) || held.is(Items.SPONGE) || held.is(Items.WET_SPONGE))) return wrongItem(e, s, held);
            }
            case WAD -> {
                if (!(held.isEmpty() || held.is(Items.PAPER) || held.is(net.minecraft.tags.ItemTags.WOOL))) return wrongItem(e, s, held);
                if (!held.isEmpty() && !creative) held.shrink(1);
            }
            case POWDER -> {
                int n = s == Step.CHARGE ? charge(e) : 1;
                if (held.is(Items.GUNPOWDER)) {
                    if (held.getCount() < n && !creative) return "A charge of " + n + " wants " + n + " gunpowder.";
                    if (!e.took) {
                        if (!creative) held.shrink(n);
                        if (s == Step.CHARGE) e.charged = n;
                        e.took = true;
                    }
                } else if (held.isEmpty()) {
                    if (!e.took && !take(level, e, s)) return "No gunpowder in your hand, and " + e.powder + " in the keg.";
                } else {
                    return wrongItem(e, s, held);
                }
            }
            case SHOT -> {
                Ammo a = SiegeEngineEntity.ammoOf(held);
                if (a != null && k.takes(a)) {
                    if (!e.took) {
                        if (!creative) held.shrink(1);
                        e.loadingShot = a;
                        e.took = true;
                    }
                } else if (held.isEmpty()) {
                    if (!e.took && !take(level, e, s)) return "No " + k.usual().word + " in your hand or on its pile.";
                } else {
                    return wrongItem(e, s, held);
                }
            }
        }
        e.handWorker = p.getUUID();
        e.handStep = s;
        e.players.put(p.getUUID(), now);
        p.swing(InteractionHand.MAIN_HAND, true);
        p.displayClientMessage(Component.literal(capital(s.doing) + "...").withStyle(ChatFormatting.GOLD), true);
        return null;
    }

    /** The wrong thing in hand for this step: what comes first, or what it wants. */
    static String wrongItem(SiegeEngineEntity e, Step s, ItemStack held) {
        // Held for a later step? Then this one first.
        Step[] c = cycle(e.kind());
        boolean later = false;
        for (int i = index(e) + 1; i < c.length; i++) if (fits(e.kind(), c[i], held)) later = true;
        if (later || fireTool(held)) return capital(s.label) + " first.";
        return capital(s.label) + ": " + s.needWords(e.kind()) + ".";
    }

    /** Would this in hand do for that step? */
    static boolean fits(Engine k, Step s, ItemStack held) {
        return switch (s.need) {
            case HAND -> held.isEmpty();
            case SWAB -> held.is(Items.WATER_BUCKET) || held.is(Items.SPONGE) || held.is(Items.WET_SPONGE);
            case WAD -> held.is(Items.PAPER) || held.is(net.minecraft.tags.ItemTags.WOOL);
            case POWDER -> held.is(Items.GUNPOWDER);
            case SHOT -> {
                Ammo a = SiegeEngineEntity.ammoOf(held);
                yield a != null && k.takes(a);
            }
        };
    }

    /** A light for the touch-hole (the linstock): flint and steel, a torch, a fire charge. */
    static boolean fireTool(ItemStack held) {
        return held.is(Items.FLINT_AND_STEEL) || held.is(Items.TORCH) || held.is(Items.SOUL_TORCH) || held.is(Items.FIRE_CHARGE);
    }

    /**
     * [aim screen] A player does the step from the screen: a winch is lent a hand (as long as the player stays by it); any
     * other step is done with what the player's pack has for it, else out of the engine's own store. Why not, or null.
     */
    @Nullable
    static String fromScreen(ServerLevel level, SiegeEngineEntity e, ServerPlayer p) {
        if (e.state() == SiegeEngineEntity.State.IDLE) begin(e);
        Step s = e.step();
        if (e.state() != SiegeEngineEntity.State.WINDING || s == null) return SiegeEngines.whyNotWind(e);
        if (s.crank) {
            e.players.put(p.getUUID(), level.getGameTime());
            return null;
        }
        ItemStack use = ItemStack.EMPTY;
        if (s.need == Need.SWAB) {
            for (int i = 0; i < p.getInventory().getContainerSize() && use.isEmpty(); i++) {
                ItemStack st = p.getInventory().getItem(i);
                if (fits(e.kind(), s, st)) use = st;
            }
            if (use.isEmpty()) return "the swab wants a water bucket or a sponge in your pack";
        } else if (s.need == Need.POWDER || s.need == Need.SHOT) {
            for (int i = 0; i < p.getInventory().getContainerSize() && use.isEmpty(); i++) {
                ItemStack st = p.getInventory().getItem(i);
                if (fits(e.kind(), s, st)) use = st;
            }
        }
        String no = byHand(level, e, p, use, null);
        return no == null || no.isEmpty() ? null : no;
    }

    /** Tests: so many stand-in hands at it for so many ticks (as the operator's staging), 0 to take them away. */
    public static void handsForTests(SiegeEngineEntity e, int hands, int ticks) {
        e.stagedHands = hands;
        e.stagedUntil = e.level().getGameTime() + ticks;
    }

    /** Tests: a cannon's powder in its keg. */
    public static void powderForTests(SiegeEngineEntity e, int n) {
        e.powder = n;
        e.syncPile();
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
