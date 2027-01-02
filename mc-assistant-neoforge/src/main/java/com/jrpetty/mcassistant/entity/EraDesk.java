package com.jrpetty.mcassistant.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [eras] The town's economy page (client/EraScreen), opened from the town's books: where its economy has come to and
 * when, what the next stage wants, what is locked, and the plan board (a collective's targets for each line of work, set
 * by its leader; the road the leader would push the council toward). Asked by the screen (net/EraNetwork); nothing it
 * sends is trusted: the town is the one named if the player could open its books, and only its leader sets anything.
 */
public final class EraDesk {

    private EraDesk() {}

    /** The town the screen asks about: the one it names, else the nearest to the player. */
    @Nullable
    static Villages.Village town(ServerPlayer p, CompoundTag args) {
        if (args.hasUUID("village")) {
            Villages.Village v = Villages.get(args.getUUID("village"));
            if (v != null) return v;
        }
        return Villages.nearest(p.level(), p.blockPosition(), Villages.VILLAGE_RANGE * 2);
    }

    /** Is this player the town's leader (who may set the plan and push the road)? */
    static boolean leads(ServerPlayer p, UUID village) {
        UUID l = PlayerLeader.leaderId(village);
        return l != null && l.equals(p.getUUID());
    }

    /** The page: the era's snapshot, the plan board, and what this player may do on it. */
    public static CompoundTag page(ServerLevel level, ServerPlayer p, Villages.Village v) {
        UUID id = v.id();
        CompoundTag t = EconomyEra.snapshot(level, id);
        t.putString("name", Villages.name(id));
        t.putUUID("village", id);
        t.put("plan", Collective.page(level, id));
        t.putBoolean("leads", leads(p, id));
        t.putBoolean("planned", EconomyEra.collective(id));
        t.putDouble("given", Barter.given(id, p.getUUID()));
        t.putLong("struck", CoinPress.struckInAll(id));
        return t;
    }

    /** From the screen: "page"; "target" {line, target}; "propose" {way}. Answers with the page and a word. */
    public static void act(ServerPlayer p, String action, CompoundTag args) {
        if (!(p.level() instanceof ServerLevel level)) return;
        Villages.Village v = town(p, args);
        if (v == null) {
            send(p, net.minecraft.nbt.CompoundTag::new, "No town near enough to read its economy.");
            return;
        }
        UUID id = v.id();
        String said = "";
        switch (action) {
            case "target" -> {
                Collective.Line l = Collective.Line.named(args.getString("line"));
                if (!leads(p, id)) said = "Only the town's leader sets the plan's targets.";
                else if (!EconomyEra.collective(id)) said = "There's no plan to set: " + Villages.name(id) + " runs on " + EconomyEra.label(id).toLowerCase(java.util.Locale.ROOT) + ".";
                else if (l == null) said = "No such line of work on the plan.";
                else said = Collective.setTarget(id, l, args.getInt("target"), p.getName().getString());
            }
            case "propose" -> {
                if (!leads(p, id)) said = "Only the town's leader puts the town's road to the council.";
                else if (!EconomyEra.coin(id)) said = "The road is taken at the market switch: " + Villages.name(id) + " has struck no coin yet. Your proposal is noted for then.";
                if (leads(p, id)) said = (said.isEmpty() ? "" : said + " ") + Collective.propose(id, args.getInt("way"), p.getName().getString());
            }
            default -> { }
        }
        CompoundTag page = page(level, p, v);
        send(p, () -> page, said);
    }

    private static void send(ServerPlayer p, java.util.function.Supplier<CompoundTag> page, String said) {
        CompoundTag t = page.get();
        if (!said.isEmpty()) t.putString("said", said);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new com.jrpetty.mcassistant.net.EraPayload(t));
    }
}
