package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [mayormind] Operators only, for the camera (never a player's way in: every step a player takes is a page, a talk line or a
 * button): {@code /village mindstage <scene> <player>} sets up the nearest town for a shot of its mind.
 * <ul>
 * <li>"martial" / "mercantile" / "devout": the town given that mind outright (and the Stone Age), trades set out (farmers,
 *     miners, two on the watch), the treasury stocked, the player made its leader;</li>
 * <li>"near": the three nearest grown folk walk over to the player;</li>
 * <li>"talk1", "talk2": the player's talk screen opened on the nearest folk, or the second nearest;</li>
 * <li>"stand": the player standing in an election called now, promising the town's first wish;</li>
 * <li>"debate": a debate at the board, the player there.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class MindStage {

    private MindStage() {}

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("village").then(Commands.literal("mindstage").requires(s -> s.hasPermission(2))
            .then(Commands.argument("scene", StringArgumentType.word()).then(Commands.argument("who", EntityArgument.player()).executes(c -> {
                ServerPlayer p = EntityArgument.getPlayer(c, "who");
                String said = stage(p, StringArgumentType.getString(c, "scene"));
                c.getSource().sendSuccess(() -> Component.literal("MINDSTAGE " + said), false);
                return 1;
            })))));
    }

    static List<VillageFolkEntity> nearest(ServerPlayer p, UUID village) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && !f.isBaby() && !f.isSleeping()) out.add(f);
        out.sort((a, b) -> Double.compare(a.distanceToSqr(p), b.distanceToSqr(p)));
        return out;
    }

    static String stage(ServerPlayer p, String scene) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = Villages.nearest(level, p.blockPosition(), 400);
        if (v == null) return "no town near";
        UUID id = v.id();
        switch (scene) {
            case "martial", "mercantile", "devout" -> {
                Identity.seedForTests(level, v);
                for (Ethos.Axis a : Ethos.Axis.values()) Ethos.setForTests(id, a, 0);
                if (scene.equals("martial")) { Ethos.setForTests(id, Ethos.Axis.WAR, 78); Ethos.setForTests(id, Ethos.Axis.WAYS, 35); }
                if (scene.equals("mercantile")) { Ethos.setForTests(id, Ethos.Axis.TRADE, 78); Ethos.setForTests(id, Ethos.Axis.DOORS, 40); }
                if (scene.equals("devout")) { Ethos.setForTests(id, Ethos.Axis.FAITH, 75); Ethos.setForTests(id, Ethos.Axis.RANK, 35); }
                Villages.ageForTests(id, Villages.Age.STONE);
                int i = 0;
                for (VillageFolkEntity f : nearest(p, id)) {
                    f.setJob(i < 2 ? AssistantEntity.StationTask.GUARD : i % 3 == 0 ? AssistantEntity.StationTask.MINE : AssistantEntity.StationTask.FARM);
                    f.persona().met(p.getUUID());
                    i++;
                }
                if (Ledger.coins(id) < 400) Ledger.addCoins(id, 400 - Ledger.coins(id));
                if (!PlayerLeader.leads(id, p.getUUID())) {
                    if (!Citizens.is(id, p.getUUID())) Ledger.addCitizen(id, p.getUUID(), p.getName().getString());
                    TownMind.installForTests(level, v, p);
                }
                MindPolicy.forget(id);
                TownMind.morning(level, v, level.getDayTime() / 24000L);
                return scene + ": " + TownMind.character(id) + "; " + String.join(", ", MindGoals.goalsForTests(id));
            }
            case "near" -> {
                int n = 0;
                for (VillageFolkEntity f : nearest(p, id)) {
                    if (n++ >= 3) break;
                    f.getNavigation().moveTo(p.getX() + (n - 2) * 1.6, p.getY(), p.getZ() + 2.5, 1.0);
                }
                return "called " + Math.min(3, n) + " over";
            }
            case "talk1", "talk2" -> {
                List<VillageFolkEntity> fs = nearest(p, id);
                int k = scene.equals("talk1") ? 0 : 1;
                if (fs.size() <= k) return "nobody near";
                FolkTalk.open(fs.get(k), p);
                return "talking to " + fs.get(k).displayNameCap();
            }
            case "stand" -> {
                List<Pledges.Pledge> mine = new ArrayList<>();
                for (Pledges.Pledge pl : Pledges.offered(level, id)) if (pl.kind() == Pledges.Kind.MIND && mine.size() < 2) mine.add(pl);
                if (PlayerLeader.leads(id, p.getUUID())) {
                    PlayerLeader.leave(level, v, level.getDayTime() / 24000L, "stood down for the camera");
                    Villages.elderGone(id, p.getUUID());
                }
                TownMind.standForTests(level, v, p, mine);
                return "standing: " + String.join(", ", TownMind.candidatesForTests(id));
            }
            case "debate" -> {
                return CampaignTrail.startDebate(level, p) + " " + TownMind.debateForTests(id);
            }
            default -> {
                return "scenes: martial, mercantile, devout, near, talk1, talk2, stand, debate";
            }
        }
    }
}
