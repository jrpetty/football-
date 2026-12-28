package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.AssistantActions;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Client → server orders. The Orders screen isn't a container, so it can't ride
 * the vanilla button channel the management screen uses; this is its wire.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class AssistantNetwork {

    private AssistantNetwork() {}

    /** How far away an order may be given — generous, but not unlimited. */
    private static final double ORDER_RANGE = 48.0;

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(OrderPayload.TYPE, OrderPayload.STREAM_CODEC, AssistantNetwork::handleOrder);
        registrar.playToServer(ZonePayload.TYPE, ZonePayload.STREAM_CODEC, AssistantNetwork::handleZone);
        registrar.playToServer(PlotOrderPayload.TYPE, PlotOrderPayload.STREAM_CODEC, AssistantNetwork::handlePlotOrder);
        registrar.playToClient(PlotListPayload.TYPE, PlotListPayload.STREAM_CODEC, AssistantNetwork::handlePlotList);
        // Talking with the folk of a village: anybody may, nobody owns them.
        registrar.playToServer(FolkTalkPayload.TYPE, FolkTalkPayload.STREAM_CODEC, AssistantNetwork::handleFolkTalk);
        registrar.playToClient(FolkReplyPayload.TYPE, FolkReplyPayload.STREAM_CODEC, AssistantNetwork::handleFolkReply);
        registrar.playToClient(FolkSpeechPayload.TYPE, FolkSpeechPayload.STREAM_CODEC, AssistantNetwork::handleFolkSpeech);
        // The village journal (J): the status of the village the player stands in, on a page.
        registrar.playToServer(VillageAskPayload.TYPE, VillageAskPayload.STREAM_CODEC, AssistantNetwork::handleVillageAsk);
        registrar.playToClient(VillagePagePayload.TYPE, VillagePagePayload.STREAM_CODEC, AssistantNetwork::handleVillagePage);
        // The town's books, for the analytics screen (the board, the journal's Analytics button, /village stats).
        registrar.playToClient(CityStatsPayload.TYPE, CityStatsPayload.STREAM_CODEC, AssistantNetwork::handleCityStats);
        // Founding a village: the board asks how many (the founding screen), the screen answers.
        registrar.playToClient(FoundingScreenPayload.TYPE, FoundingScreenPayload.STREAM_CODEC, AssistantNetwork::handleFoundingScreen);
        registrar.playToServer(FoundingChoicePayload.TYPE, FoundingChoicePayload.STREAM_CODEC, AssistantNetwork::handleFoundingChoice);
        // Fast time: the keys and the journal's buttons ask, the server answers once a second.
        registrar.playToServer(TimeSpeedAskPayload.TYPE, TimeSpeedAskPayload.STREAM_CODEC, AssistantNetwork::handleTimeSpeedAsk);
        registrar.playToClient(TimeSpeedPayload.TYPE, TimeSpeedPayload.STREAM_CODEC, AssistantNetwork::handleTimeSpeed);
    }

    private static void handleTimeSpeedAsk(TimeSpeedAskPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                com.jrpetty.mcassistant.TimeSpeed.ask(player, payload.mode(), payload.factor());
            }
        });
    }

    /** Clientbound: the class behind this call only loads on the client. */
    private static void handleTimeSpeed(TimeSpeedPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.TimeSpeedClient.heard(payload.factor(), payload.actualX10()));
    }

    private static void handleVillageAsk(VillageAskPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !(player.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
            if (payload.what() == com.jrpetty.mcassistant.entity.GuideFacts.ASK) {   // [guide31] the Guide's few facts, town or none
                com.jrpetty.mcassistant.entity.GuideFacts.send(player);
                return;
            }
            com.jrpetty.mcassistant.entity.Villages.Village v = com.jrpetty.mcassistant.entity.Villages.nearest(level,
                player.blockPosition(), com.jrpetty.mcassistant.entity.Villages.VILLAGE_RANGE * 4);
            if (v == null) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new VillagePagePayload("No village", "There is no village near enough to tell you about. Walk into one and press the key again."));
                return;
            }
            if (payload.what() == 1) {
                // The village board, read from wherever you are talking.
                String[] page = com.jrpetty.mcassistant.entity.VillageBoards.page(
                    com.jrpetty.mcassistant.entity.VillageBoards.compose(level, v.id()));
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new VillagePagePayload(page[0], page[1]));
                return;
            }
            String title = com.jrpetty.mcassistant.entity.Villages.name(v.id());
            if (payload.what() == 2) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new VillagePagePayload(title + " — wages", com.jrpetty.mcassistant.entity.Wealth.wagesPage(level, v)));
                return;
            }
            if (payload.what() == 4) {
                sendCityStats(player, level, v);
                return;
            }
            if (payload.what() == 3) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new VillagePagePayload(title + " — economy", com.jrpetty.mcassistant.entity.Economy.page(level, v)));
                return;
            }
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new VillagePagePayload(title, journalText(level, v)));
        });
    }

    /**
     * [ages7] The journal's Village page: what the next age is waiting on (every want with what the town has and needs, as
     * village/AgeTrack writes it, for the screen's panel), then everything the village's status says.
     */
    public static String journalText(net.minecraft.server.level.ServerLevel level, com.jrpetty.mcassistant.entity.Villages.Village v) {
        String ages = "";
        try {
            ages = com.jrpetty.mcassistant.village.AgeTrack.toText(com.jrpetty.mcassistant.entity.Villages.ageTrack(level, v.id()));
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().error("[ages7] the next age's wants left off the journal", e);
        }
        return ages + com.jrpetty.mcassistant.VillageCommands.statusText(level, v);
    }

    /** The town's books, sent to a player for the analytics screen. */
    public static void sendCityStats(ServerPlayer player, net.minecraft.server.level.ServerLevel level,
                                     com.jrpetty.mcassistant.entity.Villages.Village v) {
        net.minecraft.nbt.CompoundTag books = com.jrpetty.mcassistant.entity.Annals.snapshot(level, v);
        try {
            com.jrpetty.mcassistant.entity.CivicLand.viewer(books, level, v, player);   // [civic-land] the viewer's service, knighthood, taxes owed
        } catch (RuntimeException e) {                                                  // [ui53] the books open without it
            com.mojang.logging.LogUtils.getLogger().error("[ui53] the viewer's side of the books left out", e);
        }
        try {
            com.jrpetty.mcassistant.entity.TownMapReport.viewer(books, level, v, player);   // [ui53] you, and yours, on the town map
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().error("[ui53] the viewer's side of the town map left out", e);
        }
        try {
            com.jrpetty.mcassistant.entity.FolkLinesReport.viewer(books, level, v, player);   // [featfolk] families, apprentices, respect
        } catch (RuntimeException e) {                                                  // [ui53] the books open without it
            com.mojang.logging.LogUtils.getLogger().error("[featfolk] the viewer's families and respect left out", e);
        }
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new CityStatsPayload(books));
    }

    /** Clientbound: the class behind this call only loads on the client. */
    private static void handleFoundingScreen(FoundingScreenPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.FoundingScreen.show(payload));
    }

    /**
     * Confirm and spawn. Never trusted as sent: the board must still be waiting, the player standing
     * by it, and the count two to five hundred (Founding.confirm checks all of it, and brings a count
     * over the server's founding limit, villageFoundingMost, down to it).
     */
    private static void handleFoundingChoice(FoundingChoicePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !(player.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
            if (!com.jrpetty.mcassistant.entity.Arrived.at(level, payload.board())) return;
            com.jrpetty.mcassistant.entity.Founding.Outcome said =
                com.jrpetty.mcassistant.entity.Founding.confirm(level, payload.board(), payload.count(), player);
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("<Village> " + said.message()));
        });
    }

    /** Clientbound: the class behind this call only loads on the client. */
    private static void handleCityStats(CityStatsPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.CityScreen.show(payload.data()));
    }

    private static void handleVillagePage(VillagePagePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (com.jrpetty.mcassistant.client.guide.GuideClient.heard(payload.title(), payload.text())) return;   // [guide31] the Guide's facts
            com.jrpetty.mcassistant.client.VillageScreen.show(payload.title(), payload.text());
        });
    }

    /** How near a player must stand to talk with a folk. */
    private static final double TALK_RANGE = 8.0;

    private static void handleFolkTalk(FolkTalkPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            Entity target = player.level().getEntity(payload.entityId());
            if (!(target instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity folk) || !folk.isAlive()) return;
            if (folk.distanceToSqr(player) > TALK_RANGE * TALK_RANGE) return;
            // "Let me see what you're carrying": the pack screen, not an answer. Anyone may
            // look; only an owner may handle (AssistantMenu.mayHandle), and folk have none.
            if (payload.topic() == com.jrpetty.mcassistant.entity.TalkTopic.PACK.ordinal()) {
                folk.openManagementScreen(player);
                return;
            }
            // [shops-homes] A trade's business (For sale, the bank, Mend this, a haggle): its service screen, one way to do it.
            if (com.jrpetty.mcassistant.entity.ServicePoints.fromTalk(folk, player, com.jrpetty.mcassistant.entity.TalkTopic.of(payload.topic()))) return;
            String text = payload.text().length() > FolkTalkPayload.MAX_TEXT
                ? payload.text().substring(0, FolkTalkPayload.MAX_TEXT) : payload.text();
            com.jrpetty.mcassistant.entity.FolkTalk.handle(folk, player,
                com.jrpetty.mcassistant.entity.TalkTopic.of(payload.topic()), text);
        });
    }

    /** Clientbound, like the plot book: the class behind these calls only loads on the client. */
    private static void handleFolkReply(FolkReplyPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.FolkTalkClient.reply(payload));
    }

    private static void handleFolkSpeech(FolkSpeechPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.FolkTalkClient.speech(payload));
    }

    private static void handleOrder(OrderPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            Entity target = player.level().getEntity(payload.entityId());
            // Never trust the client: it must be a real assistant, owned by this
            // player, in this world, and close enough to be shouted at.
            if (!(target instanceof AssistantEntity assistant)) return;
            if (!assistant.isOwner(player)) return;
            if (assistant.distanceToSqr(player) > ORDER_RANGE * ORDER_RANGE) {
                assistant.say("Too far away to hear you — get closer.");
                return;
            }
            AssistantActions.apply(assistant, player, payload.action());
        });
    }

    /** A zone drawn on the map. Looser range than a spoken order — the map
     *  legitimately shows the whole operation — but the same ownership rule,
     *  a hard cap on the footprint, and the server picks the Y itself. */
    private static void handleZone(ZonePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            Entity target = player.level().getEntity(payload.entityId());
            if (!(target instanceof AssistantEntity assistant)) return;
            if (!assistant.isOwner(player)) return;
            if (assistant.distanceToSqr(player) > 256.0 * 256.0) return;
            int minX = Math.min(payload.minX(), payload.maxX());
            int maxX = Math.max(payload.minX(), payload.maxX());
            int minZ = Math.min(payload.minZ(), payload.maxZ());
            int maxZ = Math.max(payload.minZ(), payload.maxZ());
            if (maxX - minX < 3 || maxZ - minZ < 3) {
                assistant.say("That plot's too small to work — drag a bigger box.");
                return;
            }
            if (maxX - minX > 96 || maxZ - minZ > 96) {
                assistant.say("That's more ground than I can work — keep it under 96 blocks a side.");
                return;
            }
            int y = assistant.blockPosition().getY();
            com.jrpetty.mcassistant.entity.WorkZone old = assistant.workZone();
            com.jrpetty.mcassistant.entity.WorkZone drawn =
                com.jrpetty.mcassistant.entity.WorkZone.of(
                    new net.minecraft.core.BlockPos(minX, y, minZ),
                    new net.minecraft.core.BlockPos(maxX, y, maxZ),
                    old != null ? old.depth() : com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH);
            // Drawn ground is staked ground: it goes in the plot book named,
            // like the wand's, so the plots menu sees every field however it
            // was marked.
            com.jrpetty.mcassistant.ZonePresets.Preset staked =
                com.jrpetty.mcassistant.ZonePresets.stake(player, drawn, assistant.stationTask());
            assistant.assignPlot(drawn, staked.name());
            assistant.say("\"" + staked.name() + "\" it is — " + drawn.describe() + ".");
        });
    }

    /**
     * The plots menu. One serverbound payload carries every button on it; the
     * answer to all of them is the same — the refreshed plot book — so the
     * open screen updates itself after each click.
     */
    /** The last bot ordered from the book, per owner — what Undo takes back. */
    private static final java.util.Map<java.util.UUID, Integer> lastOrdered =
        new java.util.concurrent.ConcurrentHashMap<>();

    private static void handlePlotOrder(PlotOrderPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            switch (payload.op()) {
                case 1 -> {   // stake a plot where the player stands
                    com.jrpetty.mcassistant.ZonePresets.Preset staked =
                        com.jrpetty.mcassistant.ZonePresets.stake(player,
                            com.jrpetty.mcassistant.entity.WorkZone.around(
                                player.blockPosition(), 12,
                                com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH),
                            AssistantEntity.StationTask.NONE);
                    player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                        "Staked \"" + staked.name() + "\" — 25 by 25, right here."), true);
                }
                case 2 -> {   // toggle a bot on a plot
                    com.jrpetty.mcassistant.ZonePresets.Preset preset =
                        com.jrpetty.mcassistant.ZonePresets.byName(player, payload.plotName());
                    Entity target = player.level().getEntity(payload.entityId());
                    if (preset == null || !(target instanceof AssistantEntity assistant)) break;
                    if (!assistant.isOwner(player)) break;
                    if (assistant.distanceToSqr(player) > 256.0 * 256.0) break;
                    lastOrdered.put(player.getUUID(), assistant.getId());
                    if (preset.zone().equals(assistant.workZone())) {
                        assistant.leavePlot();
                        assistant.say("Off \"" + preset.name() + "\" — waiting on your word.");
                    } else {
                        com.jrpetty.mcassistant.ZonePresets.applyGround(assistant, preset);
                        // Bare ground learns from its first worker, so the plot
                        // row stops reading as untyped the moment someone with
                        // a trade steps onto it.
                        if (preset.job() == AssistantEntity.StationTask.NONE
                            && assistant.stationTask() != AssistantEntity.StationTask.NONE) {
                            com.jrpetty.mcassistant.ZonePresets.stake(
                                player, preset.zone(), assistant.stationTask());
                        }
                        assistant.say("On \"" + preset.name() + "\" now"
                            + (assistant.stationTask() == AssistantEntity.StationTask.NONE
                               ? " — set the plot's trade (or mine) and I'll get to it." : "."));
                    }
                }
                case 3 -> com.jrpetty.mcassistant.ZonePresets.forget(player, payload.plotName());
                case 4 -> com.jrpetty.mcassistant.ZonePresets.rename(player, payload.plotName());
                case 6 -> {   // copy the picked plot as a blueprint
                    com.jrpetty.mcassistant.ZonePresets.Preset preset =
                        com.jrpetty.mcassistant.ZonePresets.byName(player, payload.plotName());
                    if (preset != null) {
                        com.jrpetty.mcassistant.ZonePresets.copyBlueprint(player, preset);
                        player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            "Copied \"" + preset.name() + "\" — stand where the new one goes and press Stamp."), true);
                    }
                }
                case 7 -> {   // stamp the blueprint where the player stands
                    com.jrpetty.mcassistant.ZonePresets.Preset staked =
                        com.jrpetty.mcassistant.ZonePresets.stampBlueprint(player);
                    player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                        staked == null
                            ? "Nothing copied yet — pick a plot and press Copy first."
                            : "Stamped \"" + staked.name() + "\" — chest spots are lit for a moment."), true);
                }
                case 9 -> {   // every free hand onto the picked plot
                    com.jrpetty.mcassistant.ZonePresets.Preset preset =
                        com.jrpetty.mcassistant.ZonePresets.byName(player, payload.plotName());
                    if (preset != null) {
                        int put = 0;
                        for (AssistantEntity mate : AssistantEntity.allFor(player.getUUID())) {
                            if (!mate.isAlive() || mate.workZone() != null
                                || !mate.patchName().isEmpty()) continue;
                            // A hauler with a linked route is working, not free.
                            if (mate.stationTask() == AssistantEntity.StationTask.HAUL
                                && mate.preferredChest() != null
                                && mate.deliveryChest() != null) continue;
                            if (mate.distanceToSqr(player) > 256.0 * 256.0) continue;
                            com.jrpetty.mcassistant.ZonePresets.applyGround(mate, preset);
                            mate.say("On \"" + preset.name() + "\" with the rest.");
                            put++;
                        }
                        player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            put == 0 ? "Nobody's free to send."
                                : put + (put == 1 ? " hand" : " hands")
                                    + " put on \"" + preset.name() + "\"."), true);
                    }
                }
                case 10 -> {   // take back the last order given from the book
                    Integer id = lastOrdered.get(player.getUUID());
                    AssistantEntity bot = id != null
                        && player.level().getEntity(id) instanceof AssistantEntity a
                        && a.isAlive() ? a : null;
                    if (bot == null || !bot.undoOrder()) {
                        player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            "Nothing to take back yet."), true);
                    } else {
                        player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            bot.getAssistantName() + " goes back to how they stood."), true);
                    }
                }
                case 8 -> {   // the plot's working hours
                    AssistantEntity.Shift next =
                        com.jrpetty.mcassistant.ZonePresets.cycleShift(player, payload.plotName());
                    if (next != null) {
                        player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            "\"" + payload.plotName() + "\" works " + next.label + " now."), true);
                    }
                }
                case 5 -> {   // give the plot a trade — the ground defines the work
                    AssistantEntity.StationTask next =
                        com.jrpetty.mcassistant.ZonePresets.cycleTrade(player, payload.plotName());
                    if (next != null) {
                        player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            "\"" + payload.plotName() + "\" is "
                            + (next == AssistantEntity.StationTask.NONE
                               ? "bare ground now — workers keep their own trades."
                               : next.label + " ground now.")), true);
                    }
                }
                default -> { }
            }
            sendPlotBook(player);
        });
    }

    /** The plot book as the menu shows it, freshly counted: workers, what
     *  they banked today, and the ground's condition score. */
    public static void sendPlotBook(ServerPlayer player) {
        // Ground worked from before the book existed — or set by any path the
        // book ever missed — is ADOPTED the moment the book opens: every area
        // a bot is working shows up here, named and ready to crew. Overlapping
        // ground counts as known, so two bots on drifted zones can never make
        // the book flip an entry back and forth between them.
        for (AssistantEntity mate : AssistantEntity.allFor(player.getUUID())) {
            if (!mate.isAlive() || mate.workZone() == null) continue;
            boolean known = false;
            for (com.jrpetty.mcassistant.ZonePresets.Preset p
                    : com.jrpetty.mcassistant.ZonePresets.list(player)) {
                if (p.zone().equals(mate.workZone())
                    || p.zone().containsColumn(mate.workZone().center())
                    || mate.workZone().containsColumn(p.zone().center())) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                com.jrpetty.mcassistant.ZonePresets.Preset adopted =
                    com.jrpetty.mcassistant.ZonePresets.stake(
                        player, mate.workZone(), mate.stationTask());
                mate.adoptPatchName(adopted.name());
            }
        }
        java.util.List<PlotListPayload.Entry> entries = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.ZonePresets.Preset p
                : com.jrpetty.mcassistant.ZonePresets.list(player)) {
            int workers = 0, yield = 0;
            for (AssistantEntity mate : AssistantEntity.allFor(player.getUUID())) {
                if (mate.isAlive() && p.zone().equals(mate.workZone())) {
                    workers++;
                    yield += mate.producedTodayTotal();
                }
            }
            entries.add(new PlotListPayload.Entry(
                p.name(),
                p.job() == AssistantEntity.StationTask.NONE ? "" : p.job().title,
                p.zone().min().getX(), p.zone().min().getZ(),
                p.zone().max().getX(), p.zone().max().getZ(),
                p.zone().depth(),
                workers,
                yield,
                com.jrpetty.mcassistant.ZonePresets.health(player.serverLevel(), p),
                com.jrpetty.mcassistant.ZonePresets.chestFill(player.serverLevel(), p),
                p.shift().label));
        }
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
            player, new PlotListPayload(entries));
    }

    /** Clientbound: the plot book arrives — hand it to the client side. The
     *  class behind this call only loads on the client, and a dedicated server
     *  never receives a clientbound payload in the first place. */
    private static void handlePlotList(PlotListPayload payload, IPayloadContext context) {
        context.enqueueWork(() ->
            com.jrpetty.mcassistant.client.PlotsClient.showPlots(payload.plots()));
    }
}
