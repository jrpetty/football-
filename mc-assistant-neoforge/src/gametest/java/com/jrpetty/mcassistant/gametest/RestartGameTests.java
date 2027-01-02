package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * A town survives the world being saved, quit and opened again, wherever it stands — the spawn chunks too.
 *
 * <p>The server opens a world in this order: ServerAboutToStart, then the levels load (the spawn chunks brought up and
 * waited on, the chunks a town held put back), then ServerStarting. A chunk's entities are read as soon as its file is
 * in, so a town's folk in those chunks put their town back on the register (Villages.restore, from their save data)
 * before ServerStarting. The test replays that order on the real event bus: the opening event, a folk read back from
 * its save as the level load reads it, the starting event; the town must still be on the register, where it was, and
 * a town action must find it. On ground of its own: x 9,460,000, z 92000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class RestartGameTests {

    private static final String EMPTY = "empty";

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "rs01_town_survives_restart")
    public static void rs01_town_survives_restart(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 9_460_000, z = 92000;
        Kit.hold(level, x, z, 16);
        Kit.prepare(level, x, z, 16);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null && f.ownerId() != null, "a town");
        UUID id = f.ownerId();
        Villages.Village before = Villages.get(id);
        helper.assertTrue(before != null, "on the register");
        // Saved with the world.
        CompoundTag saved = new CompoundTag();
        helper.assertTrue(f.save(saved), "the folk saved");

        // The world closed: its register is only memory, gone with it (the folk carry the town).
        Villages.offTheRegisterForTests(id);
        boolean wiped = Villages.get(id) == null;
        // The world opens again: the opening event, then the level load reads the folk back (its chunk is in at once,
        // as the spawn chunks are), then the starting event, with the session's reset.
        NeoForge.EVENT_BUS.post(new ServerAboutToStartEvent(level.getServer()));
        Entity read = EntityType.loadEntityRecursive(saved, level, e -> e);
        helper.assertTrue(read instanceof VillageFolkEntity, "the folk read back from its save");
        boolean restored = Villages.get(id) != null;
        NeoForge.EVENT_BUS.post(new ServerStartingEvent(level.getServer()));
        Villages.Village after = Villages.get(id);
        Villages.Village found = Villages.nearest(level, heart, Villages.VILLAGE_RANGE);
        Kit.log("rs01 town " + Villages.name(id) + " at " + before.centre().toShortString() + ": off the register when the world closed " + wiped
            + "; the folk read back put it there " + restored + "; after the starting event "
            + (after == null ? "GONE" : "on the register at " + after.centre().toShortString()) + "; a town action finds "
            + (found == null ? "no village within reach" : Villages.name(found.id())));
        read.discard();                                                    // only read, never added: nothing to tidy in the world

        helper.assertTrue(wiped, "a closed world leaves the town off the register");
        helper.assertTrue(restored, "its folk, read back, put the town on the register");
        helper.assertTrue(after != null && after.centre().equals(before.centre()) && after.dim().equals(before.dim()),
            "and it is still there once the server has started, where it was");
        helper.assertTrue(found != null && found.id().equals(id), "a town action finds it, not 'No village within reach'");
        helper.succeed();
    }
}
