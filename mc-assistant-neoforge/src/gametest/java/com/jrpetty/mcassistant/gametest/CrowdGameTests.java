package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.Mishap;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** [0.380.0] A crowd kills nobody, and what does kill folk has a name. */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public final class CrowdGameTests {

    private CrowdGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 200, batch = "cw01_crowd")
    public static void cw01_crowd(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        VillageFolkEntity f = McAssistantMod.VILLAGE_FOLK.get().create(level);
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        level.addFreshEntity(f);
        float before = f.getHealth();
        var from = level.damageSources();
        boolean took = f.hurt(from.cramming(), 6.0f);
        helper.assertTrue(!took && f.getHealth() == before, "a crowd does it no harm: " + before + " to " + f.getHealth());
        helper.assertTrue(Mishap.how(from.cramming()).equals("in a crush") && Mishap.how(from.magic()).equals("of poison")
            && Mishap.how(from.lightningBolt()).equals("struck by lightning") && Mishap.how(from.wither()).equals("of the withering"),
            "each has its name: " + Mishap.how(from.magic()) + ", " + Mishap.how(from.lightningBolt()));
        f.discard();
        helper.succeed();
    }
}
