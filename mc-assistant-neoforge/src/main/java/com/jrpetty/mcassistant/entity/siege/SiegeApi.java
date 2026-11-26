package com.jrpetty.mcassistant.entity.siege;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * [battle] The siege engines' facade, as the battles see it: the trebuchet, the catapult, the ballista, the cannon and the
 * ram, deployed by a town's army, crewed, aimed and loosed. The engines themselves (their models, their ballistics, the
 * blocks they knock out of a wall) are the siege work's (branch war-siege); the battles only order them about through
 * this.
 *
 * <p><b>A stand-in until the merge.</b> This is the battle side's copy of the facade, written before the siege side's was
 * committed: the same name and the same calls. With no engines registered ({@link #get} answers {@link #NONE}) every
 * call says no, and the battles fall back on what they had before: the ram of three logs at the gate (Battlefields.ram),
 * and no engines on the field. When the two branches meet, the siege side's class replaces this one and registers its
 * engines with {@link #register}; nothing on the battle side changes.
 */
public interface SiegeApi {

    /** The engines. */
    enum Kind {
        TREBUCHET("a trebuchet", 3, 80),
        CATAPULT("a catapult", 3, 60),
        BALLISTA("a ballista", 2, 70),
        CANNON("a cannon", 2, 96),
        RAM("a ram", 4, 2);

        public final String words;
        /** Hands to work it. */
        public final int crew;
        /** How far it throws (blocks); a ram's reach is its own length. */
        public final int range;

        Kind(String words, int crew, int range) {
            this.words = words;
            this.crew = crew;
            this.range = range;
        }

        /** Does it batter (at the gate) rather than throw? */
        public boolean batters() { return this == RAM; }
    }

    /** One engine in the field: its id, kind, town, where it stands, whether it is crewed and ready to loose. */
    record Engine(UUID id, Kind kind, UUID town, BlockPos at, boolean crewed, boolean ready) {}

    /** Can the town build this engine now (its age, its stores, the config)? Null if it can; else why not, in words. */
    @Nullable String cannot(ServerLevel level, UUID town, Kind kind);

    /** Deploy an engine of this town's at this spot, facing this way (degrees, as the game's yaw). Its id, or null. */
    @Nullable UUID deploy(ServerLevel level, UUID town, Kind kind, BlockPos at, float yaw);

    /** Put these folk to work the engine (they walk to it). Whether it has its crew now. */
    boolean crew(ServerLevel level, UUID engine, List<UUID> hands);

    /** Loose the engine at this spot (a ram: strike the gate before it). Whether it was loosed. */
    boolean fire(ServerLevel level, UUID engine, BlockPos target);

    /** The town's engines in the field. */
    List<Engine> engines(ServerLevel level, UUID town);

    /** Take the engine down (its timber back to the town where it can be). */
    void strike(ServerLevel level, UUID engine);

    // ------------------------------------------------------------------ the registry

    /** No engines: every call says no. */
    SiegeApi NONE = new SiegeApi() {
        @Override public String cannot(ServerLevel level, UUID town, Kind kind) { return "no engines are built in this world yet"; }
        @Override public UUID deploy(ServerLevel level, UUID town, Kind kind, BlockPos at, float yaw) { return null; }
        @Override public boolean crew(ServerLevel level, UUID engine, List<UUID> hands) { return false; }
        @Override public boolean fire(ServerLevel level, UUID engine, BlockPos target) { return false; }
        @Override public List<Engine> engines(ServerLevel level, UUID town) { return List.of(); }
        @Override public void strike(ServerLevel level, UUID engine) { }
    };

    /** The engines registered (the siege side registers its own at start-up), else NONE. */
    static SiegeApi get() {
        return Holder.api;
    }

    /** The siege side registers its engines here. */
    static void register(SiegeApi api) {
        Holder.api = api == null ? NONE : api;
    }

    /** Where the registered engines are kept. */
    final class Holder {
        private Holder() {}
        static volatile SiegeApi api = NONE;
    }
}
