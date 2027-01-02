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
            for (net.minecraft.world.item.ItemStack s : SiegeEngines.pack(e)) com.jrpetty.mcassistant.entity.SiegeTown.store(level, e.town, s);
            SiegeEngines.emptied(e);
        }
        SiegeEngines.gone(e);
        e.discard();
    }

    /**
     * [war-battle] The whole siege train in one call: every engine {@code town} has in its armoury and stores (up to the cap),
     * drawn up in a line before {@code gate} (each engine at the range it throws best at, the ram on the road), crewed out of
     * {@code folk}, the throwers firing at will on the wall either side of the gate, the ram set on the gate. What was brought.
     *
     * <p>The ram first, always: it is brought before the throwers (so the cap never leaves it behind) and manned first: four
     * hands if a thrower still gets two, three of five (three swing it as fast as four), all of four or fewer. What is left
     * is shared fairly among the throwers, two hands each before any gets a third; a thrower there are no hands for stays
     * at home rather than stand in the field unmanned, and a single hand left over goes to the ram. With no folk at all,
     * everything is brought (the engineers may man it later).
     */
    public static List<SiegeEngineEntity> siegeTrain(ServerLevel level, UUID town, BlockPos gate, net.minecraft.core.Direction out,
                                                     List<VillageFolkEntity> folk, @Nullable String battle) {
        List<SiegeEngineEntity> brought = new ArrayList<>();
        List<VillageFolkEntity> hands = new ArrayList<>(folk);
        boolean none = hands.isEmpty();
        float yaw = out.getOpposite().toYRot();
        net.minecraft.core.Direction across = out.getClockWise();
        // What it has: the ram first, then the throwers in order of worth.
        List<Engine> kinds = new ArrayList<>();
        for (Engine k : new Engine[]{ Engine.RAM, Engine.TREBUCHET, Engine.CANNON, Engine.MANGONEL, Engine.BALLISTA, Engine.BALLISTA, Engine.CANNON }) {
            if (canBuild(town, k)) kinds.add(k);
        }
        // The hands shared out before anything is brought: the ram's four, then two to each thrower, then the rest round.
        List<SiegeSpec.Engine> specs = new ArrayList<>();
        for (Engine k : kinds) specs.add(k.spec());
        int[] share = none ? new int[kinds.size()] : shares(specs, hands.size());
        int side = 0;
        for (int i = 0; i < kinds.size(); i++) {
            Engine k = kinds.get(i);
            if (!none && share[i] == 0) continue;                   // no hands for it: left at home
            double[] reach = k == Engine.RAM ? new double[]{ 10, 10 } : k.spec().reach(k.spec().usual());
            double stand = k == Engine.RAM ? 10 : Math.max(reach[0] + 2, Math.min(reach[1] - 6, reach[0] + (reach[1] - reach[0]) * 0.4));
            int lateral = k == Engine.RAM ? 0 : (side % 2 == 0 ? 1 : -1) * (4 + 6 * (side / 2));
            BlockPos at = gate.relative(out, (int) Math.round(stand)).relative(across, lateral);
            at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
            SiegeEngineEntity e = deploy(level, town, k, at, yaw, battle);
            if (e == null) continue;
            if (k != Engine.RAM) side++;
            List<VillageFolkEntity> mine = new ArrayList<>();
            for (int j = 0; j < share[i] && !hands.isEmpty(); j++) mine.add(hands.remove(0));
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

    /**
     * The hands shared out among these engines (in this order): the ram's first, four hands if a thrower still gets two, three
     * of five (three swing it as fast as four), all of four or fewer; then two to each thrower as far as they go, the rest a
     * third and a fourth round; one over goes to the ram. An engine with none is one there is nobody for.
     */
    public static int[] shares(List<SiegeSpec.Engine> kinds, int n) {
        int[] share = new int[kinds.size()];
        int left = n, ram = SiegeSpec.Engine.RAM.crew;
        for (int i = 0; i < kinds.size() && left > 0; i++) {
            if (kinds.get(i) != SiegeSpec.Engine.RAM) continue;
            share[i] = left >= ram + 2 ? ram : left == ram + 1 ? 3 : left;
            left -= share[i];
        }
        for (int i = 0; i < kinds.size() && left >= 2; i++) {
            if (kinds.get(i) == SiegeSpec.Engine.RAM) continue;
            share[i] = 2;
            left -= 2;
        }
        for (boolean more = true; more && left > 0; ) {
            more = false;
            for (int i = 0; i < kinds.size() && left > 0; i++) {
                if (kinds.get(i) == SiegeSpec.Engine.RAM || share[i] == 0 || share[i] >= kinds.get(i).crew) continue;
                share[i]++;
                left--;
                more = true;
            }
        }
        for (int i = 0; i < kinds.size() && left > 0; i++) if (kinds.get(i) == SiegeSpec.Engine.RAM) { share[i] += left; left = 0; }
        return share;
    }

    // ------------------------------------------------------------------ [siege408] unpacked and packed

    /**
     * An engine off a wagon: its parts laid out here, as sound as it was packed, for its crew to put together (SiegeTrain);
     * the caller has taken it out of the load it came in.
     */
    public static SiegeEngineEntity unpack(ServerLevel level, UUID town, SiegeSpec.Engine kind, float health, BlockPos at, float yaw, @Nullable String battle) {
        return SiegeEngines.unpack(level, kind, health, at, yaw, town, battle);
    }

    /** The word to pack it up: its crew unload it and take it apart (SiegeTrain.packed when it is down to its parts). */
    public static void packUp(SiegeEngineEntity e) {
        SiegeEngines.packUp(e);
    }

    /** Down to its parts there and then: everything it was and held, the engine itself gone from the field, its crew stood down. */
    public static List<net.minecraft.world.item.ItemStack> takeApart(SiegeEngineEntity e) {
        List<net.minecraft.world.item.ItemStack> all = SiegeEngines.pack(e);
        SiegeEngines.emptied(e);
        SiegeEngines.gone(e);
        e.discard();
        return all;
    }

    /** Can this engine stand here: level, dry, open ground; and (given a mark) throw to it from here with nothing in the way? */
    public static boolean standable(ServerLevel level, SiegeSpec.Engine kind, BlockPos at, @Nullable Vec3 mark) {
        return SiegeEngines.standable(level, kind, at, mark);
    }

    /** A folk come back into the world: if it slept at an engine's drill, its own weapon back in its hand. */
    public static void woken(VillageFolkEntity f) {
        SiegeCrews.woken(f);
    }

    /** Is it a ram that could not get to its gate? */
    public static boolean stuck(SiegeEngineEntity e) {
        return e.kind() == SiegeSpec.Engine.RAM && !e.gateDown() && e.order() == SiegeEngineEntity.Order.CEASE;
    }

    /** Left on the field by its side: this town's now, to be packed up and taken in by its folk. */
    public static void leave(SiegeEngineEntity e, UUID to) {
        e.town = to;
        e.battle = null;
        e.stray = true;
    }

    /** Was it left on the field (whoever's it is now has yet to take it in)? */
    public static boolean stray(SiegeEngineEntity e) {
        return e.stray;
    }

    /** Has this town an engine's makings in hand (its parts, or what they are made of), for one it knows and has not got? */
    public static boolean making(ServerLevel level, UUID town) {
        return SiegeWorks.coming(level, town);
    }

    /** Wound, loaded and held as it is laid; let go now if it is ready (its aim left alone). Whether it went. */
    public static boolean fireAsLaid(SiegeEngineEntity e) {
        e.order = SiegeEngineEntity.Order.HOLD;
        e.target = null;
        e.targetEntity = null;
        return e.level() instanceof ServerLevel level && SiegeEngines.whyNotFire(e) == null && SiegeEngines.fire(level, e, null) == null;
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

    // ------------------------------------------------------------------ [tow] moving it

    /**
     * Its crew bring it to a new place (null: stay): a horse of its town's out of the stables hitched to haul it if one can
     * be spared, else they drag it by hand, slowly; there (or stuck on the way), it is set up again before it shoots.
     */
    public static void haul(SiegeEngineEntity e, @Nullable Vec3 to) {
        SiegeTow.haulTo(e, to);
    }

    /**
     * Where it should stand to throw at this mark: on the line from the mark back to it, at the range it throws best at
     * (two-fifths into its reach), on the ground there. Null for a ram.
     */
    @Nullable
    public static Vec3 standFor(SiegeEngineEntity e, Vec3 mark) {
        if (!e.kind().throwsShot() || !(e.level() instanceof ServerLevel level)) return null;
        double[] r = reach(e);
        double stand = Math.max(r[0] + 2, Math.min(r[1] - 6, r[0] + (r[1] - r[0]) * 0.4));
        Vec3 back = new Vec3(e.getX() - mark.x, 0, e.getZ() - mark.z);
        if (back.lengthSqr() < 1e-4) return null;
        Vec3 at = mark.add(back.normalize().scale(stand));
        BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at.x, mark.y, at.z));
        return Vec3.atBottomCenterOf(top);
    }

    /** Is it on its way somewhere (a haul ordered, not there yet)? */
    public static boolean hauling(SiegeEngineEntity e) {
        return e.haulTo != null;
    }

    /** Is it hitched to something that moves it (a lead, a horse)? */
    public static boolean hitched(SiegeEngineEntity e) {
        return SiegeTow.hitched(e);
    }

    // ------------------------------------------------------------------ hearing what happens

    /** Every shot's landing (any engine): where, whose, how many blocks broken and cracked, bodies struck, or why nothing broke. */
    public static void onImpact(Consumer<SiegeImpact.Impact> listener) {
        SiegeEngines.IMPACT_HEARD.add(listener);
    }

    /**
     * Heard each time a wall's stretch gives way under the engines (a breach a few blocks wide, its rubble a slope to climb)
     * or a gate is shot down: where, the way in (foot outside, top inside), whose wall, whose engines, which side.
     */
    public static void onBreach(Consumer<WallSections.Breach> listener) {
        WallSections.HEARD.add(listener);
    }

    /** The worst-worn stretch of a town's wall still standing (0-99%), its side, and the breaches so far; null if none struck. */
    @Nullable
    public static WallSections.Wear wallWear(ServerLevel level, UUID town) {
        return WallSections.wear(level, town);
    }

    /** How worn the wall at this block is, as struck from {@code from}: 0-99%, 100 for a breach, -1 for no wall, -2 for one that will not wear. */
    public static int wallWearAt(ServerLevel level, BlockPos at, Vec3 from) {
        return WallSections.wearAt(level, at, from);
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
