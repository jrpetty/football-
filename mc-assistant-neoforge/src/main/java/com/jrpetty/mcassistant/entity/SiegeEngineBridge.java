package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * [battle] The battles' way to the siege engines: the siege work's facade (entity/siege/SiegeApi, branch war-siege: the
 * trebuchet, the mangonel, the ballista, the cannon and the ram, their crews, their aim and their shot), called by name.
 *
 * <p>The two pieces of work were built side by side on their own branches; this side calls the facade's own static
 * methods (deploy, crew, target, fireAtWill, fire, ram, pickUp, why, canBuild) as it documents them, looked up once by
 * name, so this branch builds and runs on its own (with no engines: {@link #available} is false and every call says no,
 * and the battles fall back on the old ram of three logs) and uses the engines as soon as the siege work is in the game.
 * Once both are merged the calls can be made directly; nothing else on this side changes.
 */
public final class SiegeEngineBridge {

    private SiegeEngineBridge() {}

    static final String API = "com.jrpetty.mcassistant.entity.siege.SiegeApi";

    /** The engines, by the facade's names. */
    public enum Kind { TREBUCHET, MANGONEL, BALLISTA, CANNON, RAM }

    private static volatile Boolean present;
    @Nullable private static Class<?> api, engineEnum, entityClass;

    /** Is the siege work in the game? */
    public static boolean available() {
        if (present == null) {
            try {
                api = Class.forName(API);
                engineEnum = Class.forName(API + "$Engine");
                entityClass = Class.forName("com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity");
                present = true;
            } catch (ClassNotFoundException | LinkageError e) {
                present = false;
            }
        }
        return present;
    }

    @Nullable
    private static Object call(String name, Object... args) {
        if (!available()) return null;
        try {
            for (Method m : api.getMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
                Class<?>[] p = m.getParameterTypes();
                boolean fits = true;
                for (int i = 0; i < p.length && fits; i++) fits = args[i] == null ? !p[i].isPrimitive() : box(p[i]).isInstance(args[i]);
                if (fits) return m.invoke(null, args);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            com.jrpetty.mcassistant.Guard.struck("the siege engines' facade", name, e instanceof RuntimeException r ? r : new RuntimeException(e));
        }
        return null;
    }

    private static Class<?> box(Class<?> c) {
        if (!c.isPrimitive()) return c;
        if (c == float.class) return Float.class;
        if (c == double.class) return Double.class;
        if (c == int.class) return Integer.class;
        if (c == boolean.class) return Boolean.class;
        if (c == long.class) return Long.class;
        return c;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Nullable
    private static Object engine(Kind k) {
        if (!available()) return null;
        return Enum.valueOf((Class) engineEnum, k.name());
    }

    @Nullable
    private static Entity entity(ServerLevel level, UUID id) {
        Entity e = id == null ? null : level.getEntity(id);
        return e != null && entityClass != null && entityClass.isInstance(e) ? e : null;
    }

    /** Can this town bring this engine (it knows how)? */
    public static boolean canBuild(UUID town, Kind k) {
        Object r = call("canBuild", town, engine(k));
        return r instanceof Boolean b && b;
    }

    /** Why not, when it cannot (or why the last deploy refused). */
    public static String why() {
        if (!available()) return "no siege engines in this game";
        Object r = call("why");
        return r instanceof String s && !s.isEmpty() ? s : "the town cannot bring one";
    }

    /** Bring one of the town's engines to the field here, facing this way: its id, or null (see {@link #why}). */
    @Nullable
    public static UUID deploy(ServerLevel level, UUID town, Kind k, BlockPos at, float yaw, @Nullable String battle) {
        Object e = call("deploy", level, town, engine(k), at, yaw, battle);
        return e instanceof Entity en ? en.getUUID() : null;
    }

    /** These folk to the engine's crew (they walk to their posts). How many were taken on. */
    public static int crew(ServerLevel level, UUID engine, List<UUID> hands) {
        Entity e = entity(level, engine);
        if (e == null) return 0;
        Collection<VillageFolkEntity> folk = new ArrayList<>();
        for (UUID h : hands) if (level.getEntity(h) instanceof VillageFolkEntity f) folk.add(f);
        Object r = call("crew", e, folk);
        return r instanceof Integer n ? n : 0;
    }

    /** The engine laid on a place, firing at will. */
    public static boolean fireAt(ServerLevel level, UUID engine, BlockPos target) {
        Entity e = entity(level, engine);
        if (e == null) return false;
        call("target", e, Vec3.atCenterOf(target));
        call("fireAtWill", e);
        return true;
    }

    /** The ram at the gate: pushed up to it and swung till it breaks. */
    @Nullable
    public static String ram(ServerLevel level, UUID engine, BlockPos gate) {
        Entity e = entity(level, engine);
        Object r = e == null ? null : call("ram", e, gate);
        return r instanceof String s ? s : null;
    }

    /** The engine taken back into its town's stores. */
    public static void pickUp(ServerLevel level, UUID engine) {
        Entity e = entity(level, engine);
        if (e != null) call("pickUp", e);
    }
}
