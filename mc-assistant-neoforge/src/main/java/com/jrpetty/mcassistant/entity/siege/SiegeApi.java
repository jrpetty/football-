package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.village.SiegeSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * [siege] THE FACADE for the battle side (war-battle) and anything else that wants a siege engine to do something. Every
 * call is server-side, takes the engine entity (or finds it), and returns at once; the engine then does it in the world,
 * visibly, over the next ticks (its crew walks, winds, loads, aims, fires). Nothing here teleports a folk (Blink): crews
 * walk to their posts. Nothing here makes anything out of nothing: engines come out of a town's armoury or stores, and so
 * does their shot.
 *
 * <h2>The agreement</h2>
 * <pre>
 *   // Bring an engine to the field (out of the town's armoury/stores; assembled on the spot by its crew):
 *   SiegeEngineEntity tre = SiegeApi.deploy(level, attackers, SiegeApi.Engine.TREBUCHET, campPos, yawTowardTown, battleKey);
 *   if (tre == null) log(SiegeApi.why());                 // e.g. "does not know Siege Engines yet", "has no trebuchet"
 *
 *   SiegeApi.crew(tre, List.of(folkA, folkB, folkC, folkD)); // they walk to their posts and work it
 *   SiegeApi.target(tre, wallPos);                           // aims itself (solves its controls) at a spot or ...
 *   SiegeApi.target(tre, someEntity);                        // ... follows a body
 *   SiegeApi.fireAtWill(tre);                                // the crew winds, loads and looses on its own, again and again
 *   SiegeApi.fire(tre, wallPos);                             // or: one shot on the word, as soon as it is wound and loaded
 *   SiegeApi.hold(tre);  SiegeApi.cease(tre);                // hold fire (keep wound) / stand down
 *
 *   SiegeEngineEntity ram = SiegeApi.deploy(level, attackers, SiegeApi.Engine.RAM, roadPos, yaw, battleKey);
 *   SiegeApi.crew(ram, rammers);  SiegeApi.ram(ram, gatePos); // pushed to the gate, swung till it breaks
 *   SiegeApi.onGateBroken(e -> battle.gateDown(e.gate()));   // hear when it does
 *   SiegeApi.onImpact(i -> battle.note(i));                  // every shot's landing: blocks broken, bodies struck
 *
 *   SiegeApi.ammo(tre);  SiegeApi.supply(tre, 8);            // shot in its pile; carry more up from the stores
 *
 *   // Or all of it at once: every engine the town has, drawn up before the gate, crewed, firing at will, the ram set on it.
 *   List<SiegeEngineEntity> train = SiegeApi.siegeTrain(level, attackers, gatePos, gateOutward, freeFolk, battleKey);
 *   SiegeApi.release(tre);  SiegeApi.pickUp(tre);            // crew stood down; the engine taken back into the stores
 * </pre>
 *
 * <h2>Rules it keeps (so the battle side need not)</h2>
 * <ul>
 * <li>At most {@link #maxEnginesPerBattle()} engines a side at one battle (deploy refuses past it).</li>
 * <li>Blocks are broken only where the engine's side may strike ({@link #mayStrike}): the server's switch, the world's spawn,
 *     a town's ground only by a side at war with it. A refused shot still flies and strikes bodies.</li>
 * <li>A cannon needs Black Powder known; the others Siege Engines (rams excepted: any town can fell a log).</li>
 * <li>Crew skill (shots fired at it) and crew size set the reload and the spread; a fallen hand slows it and the nearest of
 *     the town's own idle folk takes over.</li>
 * </ul>
 */
public final class SiegeApi {

    private SiegeApi() {}

    /** The engines: TREBUCHET (100-160 blocks), MANGONEL (25-75), BALLISTA (60-100, flat), CANNON (80-140), RAM. */
    public enum Engine {
        TREBUCHET, MANGONEL, BALLISTA, CANNON, RAM;

        SiegeSpec.Engine spec() {
            return SiegeSpec.Engine.valueOf(name());
        }
    }

    /** The shot: STONE (trebuchet, mangonel), BOLT (ballista), CANNONBALL (cannon), FIRE_POT (trebuchet, mangonel). */
    public enum Ammo {
        STONE, BOLT, CANNONBALL, FIRE_POT;

        SiegeSpec.Ammo spec() {
            return SiegeSpec.Ammo.valueOf(name());
        }
    }

    // ------------------------------------------------------------------ bringing them up

    /**
     * Bring one of {@code town}'s engines to the field at {@code at}, facing {@code yaw} (degrees, the game's: 0 south, 90
     * west): out of its armoury or stores, assembled over a few seconds by its crew, a dozen shot carried up from its stores
     * to its pile. {@code battle}: the battle's key (engines are counted against the cap by it), or null. Null when it
     * can't: see {@link #why()}.
     */
    @Nullable
    public static SiegeEngineEntity deploy(ServerLevel level, UUID town, Engine kind, BlockPos at, float yaw, @Nullable String battle) {
        return SiegeEngines.deploy(level, town, kind.spec(), at, yaw, battle);
    }

    /** Why the last {@link #deploy} refused ("" if it did not). */
    public static String why() {
        return SiegeEngines.why;
    }

    /** Can this town build (and bring) this kind? Rams always; cannons with Black Powder; the rest with Siege Engines. */
    public static boolean canBuild(UUID town, Engine kind) {
        return switch (kind) {
            case RAM -> true;
            case CANNON -> com.jrpetty.mcassistant.entity.SiegeTown.knows(town, com.jrpetty.mcassistant.village.InventionTree.Invention.BLACK_POWDER);
            default -> com.jrpetty.mcassistant.entity.SiegeTown.knows(town, com.jrpetty.mcassistant.village.InventionTree.Invention.SIEGE_ENGINES);
        };
    }

    /** Put an engine up with no cost (operator staging, tests): built at once, nobody's crew. */
    public static SiegeEngineEntity place(ServerLevel level, Engine kind, Vec3 at, float yaw, @Nullable UUID town, @Nullable UUID player) {
        return SiegeEngines.place(level, kind.spec(), at, yaw, town, player);
    }

    /** Taken back: the engine (and its pile) into its town's stores, the crew stood down. */
    public static void pickUp(SiegeEngineEntity e) {
        if (!(e.level() instanceof ServerLevel level)) return;
        if (e.town != null) {
            com.jrpetty.mcassistant.entity.SiegeTown.store(level, e.town, e.asItem());
            for (SiegeSpec.Ammo a : SiegeSpec.Ammo.values()) {
                if (e.pile[a.ordinal()] > 0) com.jrpetty.mcassistant.entity.SiegeTown.store(level, e.town, new net.minecraft.world.item.ItemStack(SiegeRegistry.ammoItem(a), e.pile[a.ordinal()]));
            }
            if (e.powder > 0) com.jrpetty.mcassistant.entity.SiegeTown.store(level, e.town, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GUNPOWDER, e.powder));
        }
        SiegeEngines.gone(e);
        e.discard();
    }

    /**
     * [war-battle] The whole siege train in one call: every engine {@code town} has in its armoury and stores (up to the cap),
     * drawn up in a line {@code standoff} blocks before {@code gate} (each engine at the range it throws best at, the ram on
     * the road), crewed out of {@code folk} (four to a trebuchet, three to a mangonel or cannon, two to a ballista, four to the
     * ram), the throwers firing at will on the wall either side of the gate, the ram set on the gate. What was brought.
     */
    public static List<SiegeEngineEntity> siegeTrain(ServerLevel level, UUID town, BlockPos gate, net.minecraft.core.Direction out,
                                                     List<VillageFolkEntity> folk, @Nullable String battle) {
        List<SiegeEngineEntity> brought = new ArrayList<>();
        List<VillageFolkEntity> hands = new ArrayList<>(folk);
        float yaw = out.getOpposite().toYRot();
        int side = 0;
        for (Engine k : new Engine[]{ Engine.TREBUCHET, Engine.CANNON, Engine.MANGONEL, Engine.BALLISTA, Engine.BALLISTA, Engine.CANNON, Engine.RAM }) {
            if (!canBuild(town, k)) continue;
            double[] reach = k == Engine.RAM ? new double[]{ 10, 10 } : k.spec().reach(k.spec().usual());
            double stand = k == Engine.RAM ? 10 : Math.max(reach[0] + 2, Math.min(reach[1] - 6, reach[0] + (reach[1] - reach[0]) * 0.4));
            int lateral = k == Engine.RAM ? 0 : (side % 2 == 0 ? 1 : -1) * (4 + 6 * (side / 2));
            net.minecraft.core.Direction across = out.getClockWise();
            BlockPos at = gate.relative(out, (int) Math.round(stand)).relative(across, lateral);
            at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
            SiegeEngineEntity e = deploy(level, town, k, at, yaw, battle);
            if (e == null) continue;
            if (k != Engine.RAM) side++;
            List<VillageFolkEntity> mine = new ArrayList<>();
            for (int i = 0; i < k.spec().crew && !hands.isEmpty(); i++) mine.add(hands.remove(0));
            crew(e, mine);
            if (k == Engine.RAM) {
                ram(e, gate);
            } else {
                // The wall a few blocks either side of the gate, at its middle height.
                BlockPos aimAt = gate.relative(across, lateral >= 0 ? 4 : -4).above(2);
                target(e, Vec3.atCenterOf(aimAt));
                fireAtWill(e);
            }
            brought.add(e);
        }
        return brought;
    }

    // ------------------------------------------------------------------ the crew

    /** Set these folk on the engine's crew (they walk to their posts and work it). How many were taken on. */
    public static int crew(SiegeEngineEntity e, Collection<VillageFolkEntity> folk) {
        return SiegeCrews.assign(e, folk);
    }

    /** The engine's folk crew now. */
    public static List<UUID> crewOf(SiegeEngineEntity e) {
        return e.crew();
    }

    /** Is this folk on an engine's crew (and so not in the ranks)? */
    public static boolean isCrew(VillageFolkEntity f) {
        return SiegeCrews.isCrew(f.getUUID());
    }

    /** Stand one folk down (back to the ranks or its day). */
    public static void release(VillageFolkEntity f) {
        SiegeCrews.release(f);
    }

    /** Stand the engine's whole crew down. */
    public static void release(SiegeEngineEntity e) {
        SiegeCrews.releaseAll(e);
    }

    /** A player lends a hand (counts as crew for a while, as long as it stays near): winds, as a player at the screen does. */
    @Nullable
    public static String help(SiegeEngineEntity e, ServerPlayer p) {
        return SiegeEngines.wind((ServerLevel) e.level(), e, p);
    }

    // ------------------------------------------------------------------ aim and fire

    /** Aim at a spot: the engine turns to it and sets its controls to land there. False if it is out of reach. */
    public static boolean aim(SiegeEngineEntity e, Vec3 target) {
        return e.level() instanceof ServerLevel level && SiegeEngines.aimAt(level, e, target);
    }

    /** Aim by hand: bearing (degrees) and its two controls (see SiegeSpec.Engine.a/b: elevation and power, or counterweight and sling). */
    public static void aim(SiegeEngineEntity e, float yaw, double a, double b) {
        SiegeEngines.aim(e, yaw, a, b);
    }

    /** Its target: a spot (null clears). Kept aiming at it while firing at will. */
    public static void target(SiegeEngineEntity e, @Nullable Vec3 at) {
        e.target = at;
        e.targetEntity = null;
        if (at != null) aim(e, at);
    }

    /** Its target: a body, followed as it moves. */
    public static void target(SiegeEngineEntity e, Entity body) {
        e.targetEntity = body.getUUID();
        e.target = body.position();
        aim(e, body.position());
    }

    /** Fire at will on its target: wound, loaded and let go again and again while it has shot and a crew. */
    public static void fireAtWill(SiegeEngineEntity e) {
        e.order = SiegeEngineEntity.Order.AT_WILL;
    }

    /** Hold fire: wound and loaded, it waits for the word ({@link #fire}). */
    public static void hold(SiegeEngineEntity e) {
        e.order = SiegeEngineEntity.Order.HOLD;
    }

    /** Stand down: it stops winding. */
    public static void cease(SiegeEngineEntity e) {
        e.order = SiegeEngineEntity.Order.CEASE;
    }

    /**
     * One shot at {@code target} (null: as it is aimed) as soon as it can: now, if wound and loaded; else its crew winds and
     * loads it and it goes then (it fires at will on the target till the shot is away, then holds). Why it can't ever (out of
     * reach, a ram, broken), or null.
     */
    @Nullable
    public static String fire(SiegeEngineEntity e, @Nullable Vec3 target) {
        if (!(e.level() instanceof ServerLevel level)) return "not on the server";
        if (target != null) {
            e.target = target;
            if (!SiegeEngines.aimAt(level, e, target)) return "out of reach";
        }
        String no = SiegeEngines.whyNotFire(e);
        if (no == null) return SiegeEngines.fire(level, e, null);
        if (!e.kind().throwsShot() || e.state() == SiegeEngineEntity.State.BROKEN) return no;
        if (e.order != SiegeEngineEntity.Order.AT_WILL) e.oneShot = true;
        e.order = SiegeEngineEntity.Order.AT_WILL;
        return null;
    }

    /** Wind it now (a folk crew does on its own; this starts it when nobody is at it but you want it ready). */
    @Nullable
    public static String wind(SiegeEngineEntity e) {
        return SiegeEngines.wind((ServerLevel) e.level(), e, null);
    }

    /** Load a shot of this kind out of its pile. Why not, or null. */
    @Nullable
    public static String load(SiegeEngineEntity e, Ammo kind) {
        return SiegeEngines.load((ServerLevel) e.level(), e, null, kind.spec());
    }

    /** Where it would land as aimed now (null if nowhere it can find), across the ground (blocks) and in the air (ticks). */
    public static SiegeAim.Arc predict(SiegeEngineEntity e) {
        return SiegeAim.predict(e.level(), e, null);
    }

    /** The nearest and furthest it can reach over level ground with its usual shot. */
    public static double[] reach(SiegeEngineEntity e) {
        return e.kind().reach(e.kind().usual());
    }

    // ------------------------------------------------------------------ ammunition

    /** Shot in its pile (all kinds), and loaded. */
    public static int ammo(SiegeEngineEntity e) {
        return SiegeEngines.pileTotal(e) + (e.loaded() != null ? 1 : 0);
    }

    /** Shot of one kind in its pile. */
    public static int ammo(SiegeEngineEntity e, Ammo kind) {
        return e.pile(kind.spec());
    }

    /** Carry up to {@code most} shot (and a cannon's powder) from its town's stores to its pile. How many came. */
    public static int supply(SiegeEngineEntity e, int most) {
        return e.level() instanceof ServerLevel level ? SiegeEngines.supply(level, e, most) : 0;
    }

    /** Put shot on its pile directly (operator staging and tests): no cost. */
    public static void stock(SiegeEngineEntity e, Ammo kind, int n) {
        e.pile[kind.spec().ordinal()] = Math.max(0, Math.min(SiegeEngineEntity.PILE_MOST, e.pile[kind.spec().ordinal()] + n));
        if (e.kind() == SiegeSpec.Engine.CANNON) e.powder = Math.min(SiegeEngineEntity.POWDER_MOST, e.powder + n * 4);
        e.syncPile();
    }

    // ------------------------------------------------------------------ the ram

    /** Set a ram on a gate (a door, a fence gate, or any block of one): its crew pushes it there and swings till it breaks. */
    public static String ram(SiegeEngineEntity e, BlockPos gate) {
        return SiegeEngines.ram(e, gate);
    }

    /** Has its gate given? */
    public static boolean gateDown(SiegeEngineEntity e) {
        return e.gateDown();
    }

    // ------------------------------------------------------------------ hearing what happens

    /** Every shot's landing (any engine): where, whose, how many blocks broken and cracked, bodies struck, or why nothing broke. */
    public static void onImpact(Consumer<SiegeImpact.Impact> listener) {
        SiegeEngines.IMPACT_HEARD.add(listener);
    }

    /** A ram's gate giving. */
    public static void onGateBroken(Consumer<SiegeEngineEntity> listener) {
        SiegeEngines.GATE_HEARD.add(listener);
    }

    // ------------------------------------------------------------------ looking up

    /** The engines in this level. */
    public static List<SiegeEngineEntity> engines(ServerLevel level) {
        return SiegeEngines.all(level);
    }

    /** A town's engines in the field in this level (those brought to this battle, if a key is given). */
    public static List<SiegeEngineEntity> engines(ServerLevel level, UUID town, @Nullable String battle) {
        List<SiegeEngineEntity> out = new ArrayList<>();
        for (SiegeEngineEntity e : SiegeEngines.all(level)) {
            if (town.equals(e.town) && (battle == null || battle.equals(e.battle))) out.add(e);
        }
        return out;
    }

    /** Engines within so far of a spot. */
    public static List<SiegeEngineEntity> near(ServerLevel level, Vec3 at, double r) {
        List<SiegeEngineEntity> out = new ArrayList<>();
        for (SiegeEngineEntity e : SiegeEngines.all(level)) if (e.position().distanceToSqr(at) <= r * r) out.add(e);
        return out;
    }

    /** May a shot from this side break blocks at this spot? */
    public static boolean mayStrike(ServerLevel level, BlockPos at, @Nullable UUID town, @Nullable UUID player) {
        return SiegeEngines.forbid(level, at, town, player) == null;
    }

    /** Why not (null if it may). */
    @Nullable
    public static String whyNotStrike(ServerLevel level, BlockPos at, @Nullable UUID town, @Nullable UUID player) {
        return SiegeEngines.forbid(level, at, town, player);
    }

    /** The most engines a side may have at one battle (the server's config). */
    public static int maxEnginesPerBattle() {
        return SiegeConfig.maxEngines();
    }

    /** Its state (BUILDING, IDLE, WINDING, READY, FIRING, BROKEN), hit points, what happened last and why. */
    public static SiegeEngineEntity.State state(SiegeEngineEntity e) {
        return e.state();
    }

    public static float health(SiegeEngineEntity e) {
        return e.health();
    }

    public static String status(SiegeEngineEntity e) {
        return e.status();
    }
}
