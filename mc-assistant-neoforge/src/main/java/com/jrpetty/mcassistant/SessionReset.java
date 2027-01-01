package com.jrpetty.mcassistant;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Requests;
import com.jrpetty.mcassistant.entity.Town;
import com.jrpetty.mcassistant.entity.Villages;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Nothing about a village, a crew or a claim is saved in one place — every
 * settler carries its own share and puts the register back when it loads. Which
 * means the register itself is only memory, and memory outlives a world: quit to
 * the title screen, open another world, and the new one inherited the last one's
 * villages, their age and buildings, their stores and their claim book. A
 * spawner placed near the same coordinates joined the OLD village, never made a
 * founding chest, and waited on a clock that belonged to a different world.
 *
 * <p>So the register is wiped when a world closes and again when one starts. The starting wipe runs at ServerStarting,
 * once the levels are there (some of the resets read books kept with them). But the levels load before that: the
 * spawn chunks are brought up and waited on, the chunks a town held are put back, and a chunk's folk are read as soon
 * as its file is in, putting their town back on the register — which the wipe then took off again, for good, since
 * those chunks never unload ("No village within reach" in a town full of its own folk). So from ServerAboutToStart the
 * register writes down what the folk put back (Villages.worldLoading) and puts it back again straight after the wipe
 * (Villages.worldLoaded).
 */
public final class SessionReset {

    private SessionReset() {}

    /**
     * True while a world opens or closes. The resets below are the tests' resets too, and some of them clear what is
     * kept with the world (the town affairs' letters, petitions and fund; the league table). Between tests that is a
     * clean slate; as a world opens it is the town's history lost at every restart. Those check this and forget only
     * what is in memory.
     */
    private static boolean opening;

    /** Is a world opening or closing (so what is saved with it must be left alone)? */
    public static boolean opening() {
        return opening;
    }

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        Villages.worldLoading();                            // the levels load next: what their folk put back is kept
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        try {
            session();
            com.jrpetty.mcassistant.entity.Prices.reset();  // this world's recipes, priced afresh
        } finally {
            Villages.worldLoaded();                         // the towns the loaded folk put back, back again
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        Villages.worldClosed();
        session();
        com.jrpetty.mcassistant.entity.Prices.reset();
    }

    private static void session() {
        opening = true;
        try {
            resetAll();
        } finally {
            opening = false;
        }
    }

    /** [biz25] Tests: run this as a world opening would run it (what is kept with the world left alone). */
    public static void openingForTests(Runnable r) {
        boolean was = opening;
        opening = true;
        try {
            r.run();
        } finally {
            opening = was;
        }
    }

    /** Wipe every piece of in-memory village and crew state. */
    public static void resetAll() {
        Villages.resetForTests();
        com.jrpetty.mcassistant.entity.TownMine.resetForTests();
        com.jrpetty.mcassistant.entity.PitchIn.resetForTests();       // [pitch110] nobody out with anybody
        com.jrpetty.mcassistant.entity.OutOfTheFire.reset();          // [fire468]
        com.jrpetty.mcassistant.entity.NextTown.resetForTests();      // [next467] what the towns round about have built, reckoned afresh
        VillagerTakeover.resetForTests();
        VillageSpawner.resetForTests();
        com.jrpetty.mcassistant.net.ProfileNetwork.reset();       // [folk-ui] when each player was last sent a profile
        com.jrpetty.mcassistant.net.FavouritesNetwork.reset();    // [ui] when each player was last sent its favourites
        Colonies.reset();
        AssistantEntity.resetRegistryForTests();
        Town.resetAll();
        com.jrpetty.mcassistant.entity.TerraceRows.resetForTests();   // [house34] the terraces' steps and plans, read afresh
        Requests.resetAll();
        ChunkLoad.reset();
        com.jrpetty.mcassistant.entity.TownLod.reset();
        com.jrpetty.mcassistant.entity.Wagons.reset();
        com.jrpetty.mcassistant.entity.Reach.reset();
        com.jrpetty.mcassistant.entity.Campaigns.resetSession();   // [war] the armies in the field read again from the new world's books
    }
}
