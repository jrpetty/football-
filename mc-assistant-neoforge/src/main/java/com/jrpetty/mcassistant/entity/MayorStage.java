package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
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
 * [mayor] Operators only, for the camera (never a player's way in: every step a player takes is a page, a talk or an item):
 * {@code /village mayorstage <scene> <player>} fast-forwards a player's way to the top in the nearest town.
 * <ul>
 * <li>"citizen": on the town's book and a citizen;</li>
 * <li>"influence": the town warm to it, six days' work and a gift to the works put down, the influence page open;</li>
 * <li>"trust": [mayortrust] the town's trust a candidate needs (a citizen long enough, a past post, backers who trust it, the
 *     influence: MayorPath.stage), the campaign page open;</li>
 * <li>"council": a seat on the council, the chamber open;</li>
 * <li>"stand": the town's trust staged as "trust" does, an election called for tomorrow, the player standing with two promises,
 *     the campaign page open;</li>
 * <li>"debate": a debate at the board (the player there);</li>
 * <li>"pollingday": the clock on to the morning of the vote;</li>
 * <li>"count": the count's gathering at the board now (the box opened, the ballots read, the winner);</li>
 * <li>"oath": the oath at the board; "desk": the Mayor's desk; "recall": approval low and a recall vote called.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class MayorStage {

    private MayorStage() {}

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("village").then(Commands.literal("mayorstage").requires(s -> s.hasPermission(2))
            .then(Commands.argument("scene", StringArgumentType.word()).then(Commands.argument("who", EntityArgument.player()).executes(c -> {
                ServerPlayer p = EntityArgument.getPlayer(c, "who");
                String said = stage(p, StringArgumentType.getString(c, "scene"));
                c.getSource().sendSuccess(() -> Component.literal("MAYORSTAGE " + said), false);
                return 1;
            })))));
    }

    static String stage(ServerPlayer p, String scene) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = Villages.nearest(level, p.blockPosition(), 400);
        if (v == null) return "no town near";
        UUID id = v.id(), me = p.getUUID();
        String name = p.getName().getString();
        long day = Civics.day(level);
        switch (scene) {
            case "citizen" -> {
                if (!Citizens.is(id, me)) Ledger.addCitizen(id, me, name);
                return "a citizen of " + Villages.name(id);
            }
            case "trust" -> {                                                   // [mayortrust] the town's trust, ready to stand
                List<String> trust = MayorPath.stage(level, id, me, name);
                PlayerLife.open(p, "campaign", null);
                return String.join("; ", trust);
            }
            case "influence" -> {
                if (!Citizens.is(id, me)) Ledger.addCitizen(id, me, name);
                for (AssistantEntity a : Villages.folkOf(id)) {
                    if (a instanceof VillageFolkEntity f && !f.isBaby()) {
                        f.ensurePersona();
                        f.persona().met(me);
                        if (f.persona().affinity(me) < 45) f.persona().feelFor(me, name, 45 - f.persona().affinity(me));
                    }
                }
                Standing.stir(id, me);
                Influence.workedForTests(level, id, me, 6);
                Influence.gave(level, id, me, 20);
                PlayerLife.open(p, "influence", null);
                return Influence.line(level, id, me);
            }
            case "council" -> {
                CivicPosts.grant(level, id, CivicPosts.Post.COUNCILLOR, me, name, true, "elected, staged");
                PlayerLife.open(p, "council", null);
                return "a councillor";
            }
            case "board" -> {
                BlockPos board = VillageBoards.lectern(id);
                BlockPos at = board != null ? board : v.centre();
                net.minecraft.core.Direction face = VillageBoards.facingOf(id);
                BlockPos stand = face != null ? at.relative(face, 3) : at.offset(3, 0, 0);
                p.teleportTo(level, stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, java.util.Set.of(),
                    (float) Math.toDegrees(Math.atan2(-(at.getX() - stand.getX()), at.getZ() - stand.getZ())), 10.0F);
                return "at the board " + at.getX() + " " + at.getY() + " " + at.getZ();
            }
            case "stand" -> {
                for (AssistantEntity a : Villages.folkOf(id)) {                 // the town warm to the player, for the camera's sake
                    if (a instanceof VillageFolkEntity f && !f.isBaby() && f.persona().affinity(me) < 70) f.persona().feelFor(me, name, 70 - f.persona().affinity(me));
                }
                Standing.stir(id, me);
                List<String> trust = MayorPath.stage(level, id, me, name);      // [mayortrust] days, a past post, backers, influence
                Elections.Campaign c = Elections.campaign(id);
                if (c == null || c.counted) Elections.callForTests(level, v, day + 1);
                List<Pledges.Pledge> mine = new ArrayList<>();
                for (Pledges.Pledge pl : Pledges.offered(level, id)) if (mine.size() < 2) mine.add(pl);
                Hustings.put(id, new Hustings.Stand(me, name, mine, day, false));
                c = Elections.campaign(id);
                if (c != null) Hustings.enterNow(c, id, me);
                PlayerLife.open(p, "campaign", null);
                return "standing: " + String.join(", ", Elections.standingForTests(id)) + " (" + String.join("; ", trust) + ")";
            }
            case "debate" -> {
                BlockPos board = VillageBoards.lectern(id);
                if (board != null && !Hustings.atTheBoard(id, p)) p.teleportTo(board.getX() + 2.5, board.getY(), board.getZ() + 2.5);
                String said = CampaignTrail.startDebate(level, p);
                PlayerLife.open(p, "campaign", null);
                return said;
            }
            case "pollingday" -> {
                Elections.Campaign c = Elections.campaign(id);
                if (c == null) return "no election under way";
                level.setDayTime(c.voteDay * 24000L + 1500L);
                return "the morning of day " + c.voteDay;
            }
            case "count" -> {
                boolean began = Assemblies.startNow(level, v, Assemblies.Kind.ELECTION);
                return began ? "the count is on at the board" : "the count could not begin";
            }
            case "oath" -> { return MayorDesk.swearIn(level, v, p); }
            case "desk" -> {
                PlayerLife.open(p, "desk", null);
                return "the desk";
            }
            case "recall" -> {
                if (!PlayerLeader.leads(id, me)) return "the player does not lead";
                PlayerLeader.approval(id, 25);
                PlayerLeader.recall(level, v, day);
                return "approval 25; " + Ledger.note(id, "civic.recall");
            }
            default -> { return "scenes: citizen, influence, trust, council, board, stand, debate, pollingday, count, oath, desk, recall"; }
        }
    }
}
