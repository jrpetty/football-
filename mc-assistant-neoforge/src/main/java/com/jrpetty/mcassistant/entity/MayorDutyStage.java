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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [mayorduty] Operators only, for the camera (a player's own way is the desk, the talk menu and the seal):
 * {@code /village dutystage <scene> <player>} in the nearest town.
 * <ul>
 * <li>"office": the player put in office, the treasury and the stores given something to work with;</li>
 * <li>"docket": two folk at odds, a petition, the last building finished, and the morning's docket drawn up (the desk open);</li>
 * <li>"ribbon": an opening of the nearest finished building on the desk; says where it stands;</li>
 * <li>"council": the clock to the council's afternoon, the player at the board;</li>
 * <li>a trouble's name ("strike", "famine", "sickness", "crime", "debt", "feud", "fire", "bandits", "housing", "scandal",
 *     "border"): begun now, the Problems tab open;</li>
 * <li>"morning": the job's morning, now.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class MayorDutyStage {

    private MayorDutyStage() {}

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("village").then(Commands.literal("dutystage").requires(s -> s.hasPermission(2))
            .then(Commands.argument("scene", StringArgumentType.word()).then(Commands.argument("who", EntityArgument.player()).executes(c -> {
                ServerPlayer p = EntityArgument.getPlayer(c, "who");
                String said = stage(p, StringArgumentType.getString(c, "scene"));
                c.getSource().sendSuccess(() -> Component.literal("DUTYSTAGE " + said), false);
                return 1;
            })))));
    }

    static void stock(ServerLevel level, Villages.Village v, Item it, int n) {
        for (int left = n; left > 0; left -= it.getDefaultMaxStackSize()) {
            Market.intoStores(level, v.id(), Mint.make(Mint.Reason.OPERATOR, new ItemStack(it, Math.min(left, it.getDefaultMaxStackSize()))));
        }
    }

    static String stage(ServerPlayer p, String scene) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = Villages.nearest(level, p.blockPosition(), 400);
        if (v == null) return "no town near";
        UUID id = v.id();
        long day = Civics.day(level);
        if (!scene.equals("office") && !PlayerLeader.leads(id, p.getUUID())) stage(p, "office");
        switch (scene) {
            case "office" -> {
                if (!PlayerLeader.leads(id, p.getUUID())) MayorDuty.installForTests(level, v, p);
                if (Ledger.coins(id) < 120) Ledger.addCoins(id, 120 - Ledger.coins(id));
                stock(level, v, Items.OAK_PLANKS, 64);
                stock(level, v, Items.TORCH, 16);
                stock(level, v, Items.STONE_BRICKS, 32);
                stock(level, v, Items.HONEY_BOTTLE, 8);
                return "in office in " + Villages.name(id);
            }
            case "docket" -> {
                List<VillageFolkEntity> folk = Civics.grown(id);
                if (folk.size() >= 3) {
                    VillageFolkEntity a = folk.get(1), b = folk.get(2);
                    a.life().feel(b.getUUID(), b.displayNameCap(), -60);
                    b.life().feel(a.getUUID(), a.displayNameCap(), -60);
                }
                BlockPos spot = MayorDuty.lampSpotForTests(level, v);
                if (spot != null && !folk.isEmpty()) MayorDuty.petitionForTests(level, v, folk.get(0), spot, "LIGHT");
                List<Ledger.Building> bs = Ledger.buildings(id);
                if (!bs.isEmpty()) MayorDuty.raised(id, bs.get(bs.size() - 1).structure(), bs.get(bs.size() - 1).anchor());
                DutyBook.book(id).putLong("filled", -10);
                int n = Docket.morning(level, v, day);
                Docket.ping(level, id, n);
                PlayerLife.open(p, "desk", LifePage.args("tab", "today"));
                return n + " on the desk; DISPUTE " + MayorDuty.docketIdForTests(id, Docket.Kind.DISPUTE) + " PETITION " + MayorDuty.docketIdForTests(id, Docket.Kind.PETITION);
            }
            case "ribbon" -> {
                Ledger.Building near = null;
                for (Ledger.Building b : Ledger.buildings(id)) {
                    if (b.structure().equals("colony") || b.structure().equals("guesthouse")) continue;
                    if (near == null || b.anchor().distSqr(p.blockPosition()) < near.anchor().distSqr(p.blockPosition())) near = b;
                }
                if (near == null) return "nothing built";
                Docket.ribbon(level, id, near.structure(), near.anchor(), Villages.spoken(near.structure()));
                BlockPos a = near.anchor();
                return "RIBBON " + MayorDuty.docketIdForTests(id, Docket.Kind.RIBBON) + " " + a.getX() + " " + a.getY() + " " + a.getZ() + " " + near.facing().getName();
            }
            case "council" -> {
                long to = day + Math.floorMod(Duties.Duty.COUNCIL.dow - day, 7);
                level.setDayTime(to * 24000L + 10000L);
                BlockPos b = DutyBook.hall(id);
                p.teleportTo(b.getX() + 2.5, b.getY(), b.getZ() + 2.5);
                return "the council sits on day " + to + " at " + b.getX() + " " + b.getY() + " " + b.getZ();
            }
            case "morning" -> {
                MayorDuty.morning(level, v, day);
                return "morning done";
            }
            default -> {
                Troubles.Kind k = null;
                for (Troubles.Kind x : Troubles.Kind.values()) if (x.name().toLowerCase(Locale.ROOT).equals(scene)) k = x;
                if (k == null) return "no such scene";
                if (k == Troubles.Kind.STRIKE) for (int i = 0; i < Math.min(5, Civics.grown(id).size()); i++) Civics.grown(id).get(i).setJob(AssistantEntity.StationTask.WOOD);
                boolean on = Troubles.of(id, k) != null || Troubles.trigger(level, v, k, day, true);
                PlayerLife.open(p, "desk", LifePage.args("tab", "problems"));
                CompoundTagHolder.last = Troubles.of(id, k) == null ? -1 : Troubles.of(id, k).getInt("id");
                return (on ? "begun: " : "could not begin: ") + k.words + " #" + CompoundTagHolder.last;
            }
        }
    }

    /** The last trouble staged (for the film's button presses). */
    static final class CompoundTagHolder {
        static volatile int last = -1;
    }
}
