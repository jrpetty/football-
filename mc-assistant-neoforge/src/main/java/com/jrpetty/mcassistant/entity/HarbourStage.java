package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [harbour] Operators only, for the camera (never a player's way in): {@code /village harbourstage <scene> <player>}.
 * "build" lays out a coast at the player (the land to the west, the sea to the east), founds a town there, and builds its
 * harbour to the top tier with a merchantman at the deep berth (her hold stowed), a brig at the second and a cutter part
 * built on the slip; "quay" stops at the stone quay. "sail" casts the merchantman off as a moving ship with everybody on her
 * deck; "in" brings the brig in under sail from the offing; "launch" finishes the ship on the slip and launches her; "yard"
 * starts a new one; "crane" puts cargo on the wharf for the crane; "deck", "lower", "hold", "cabin", "quarterdeck" put the
 * player there aboard the merchantman.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class HarbourStage {

    private HarbourStage() {}

    @Nullable private static UUID STAGED;

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("village").then(Commands.literal("harbourstage").requires(s -> s.hasPermission(2))
            .then(Commands.argument("scene", StringArgumentType.word()).then(Commands.argument("who", EntityArgument.player()).executes(c -> {
                ServerPlayer p = EntityArgument.getPlayer(c, "who");
                String said = stage(p, StringArgumentType.getString(c, "scene"));
                c.getSource().sendSuccess(() -> Component.literal("HARBOURSTAGE " + said), false);
                return 1;
            })))));
    }

    static String stage(ServerPlayer p, String scene) {
        ServerLevel level = p.serverLevel();
        if (scene.equals("build") || scene.equals("quay")) return build(level, p, scene.equals("build"));
        if (scene.equals("sister")) return sister(level, p);
        if (STAGED == null) {
            Villages.Village v = Villages.nearest(level, p.blockPosition(), 400);
            if (v == null) return "no town near";
            STAGED = v.id();
        }
        UUID id = STAGED;
        Ships.Ship big = first(level, id, ShipClass.MERCHANTMAN), brig = first(level, id, ShipClass.BRIG);
        switch (scene) {
            case "sail" -> {
                if (big == null || big.state != Ships.State.MOORED) return "no merchantman moored";
                HarbourConfig.movementForTests(true);
                big.cargo.clear();
                big.dest = id;
                big.cruise = true;
                big.departAt = level.getGameTime();
                big.castStep = 1;
                big.state = Ships.State.CASTING_OFF;
                Ships.dirty();
                return "casting off " + big.name;
            }
            case "passage" -> {
                // Bound for the sister port with whoever is on her deck: a passage sailed in the world.
                Ships.Ship sh = big != null && big.state == Ships.State.MOORED ? big : brig;
                if (sh == null || sh.state != Ships.State.MOORED) return "no ship moored";
                UUID to = null;
                for (UUID q : Voyages.partners(level, id)) { to = q; break; }
                if (to == null) return "no other port within reach (stage a sister port first)";
                HarbourConfig.movementForTests(true);
                sh.dest = to;
                sh.cruise = false;
                sh.departAt = level.getGameTime();
                sh.castStep = 1;
                sh.state = Ships.State.CASTING_OFF;
                Ships.dirty();
                return "casting off " + sh.name + " for " + Villages.name(to);
            }
            case "in" -> {
                if (brig == null) return "no brig";
                HarbourConfig.movementForTests(true);
                if (brig.state == Ships.State.MOORED) {
                    HarbourConfig.movementForTests(false);
                    Ships.takeUp(level, brig, false);
                    HarbourConfig.movementForTests(true);
                    brig.state = Ships.State.AT_SEA;
                }
                brig.dest = id;
                brig.castStep = -1;
                brig.arriveAt = level.getGameTime();
                Ships.tick(level, brig);
                return "sighted: " + brig.name + " " + brig.state;
            }
            case "launch" -> {
                for (Ships.Ship s : Ships.of(level, id)) {
                    if (s.state != Ships.State.YARD) continue;
                    HarbourConfig.movementForTests(true);
                    int all = Shipyard.stepsForTests(s);
                    Shipyard.stagedWork(level, Villages.get(id), s, all);
                    return "launched " + s.name + ": " + s.state;
                }
                return "nothing on the slip";
            }
            case "yardrun" -> {
                // The yard's time-lapse: the ship on the slip goes up a few dozen pieces a second, and is launched.
                HarbourConfig.movementForTests(true);
                TownJobs.instantForTests(true);
                Shipyard.fastForStage = 24;
                return "the yard at full stretch";
            }
            case "yardstop" -> {
                TownJobs.instantForTests(false);
                Shipyard.fastForStage = 0;
                return "the yard at its own pace";
            }
            case "yard" -> {
                Ledger.addCoins(id, 2000);
                String[] why = new String[1];
                Ships.Ship s = Shipyard.order(level, id, ShipClass.BRIG, null, why);
                if (s == null) return "no: " + why[0];
                return "keel laid: " + s.name;
            }
            case "load" -> {
                // [harbour] Her cargo for the sister port: into the town's stores first, then on her manifest for the dockers to carry aboard.
                Ships.Ship s = brig != null && brig.state == Ships.State.MOORED ? brig : big;
                if (s == null) return "no ship moored";
                UUID at = s.port == null ? id : s.port, to = null;
                if (!at.equals(id)) to = id;                                    // lying at the sister port: home with a load of its goods
                else for (UUID q : Voyages.partners(level, id)) { to = q; break; }
                if (to == null) return "no sister port";
                s.cargo.clear();
                Item[] goods = { Items.WHEAT, Items.OAK_LOG, Items.WHITE_WOOL, Items.IRON_INGOT, Items.WHEAT, Items.COBBLESTONE };
                for (Item it : goods) {
                    ItemStack st = new ItemStack(it, it == Items.IRON_INGOT ? 32 : 64);
                    Market.intoStores(level, at, Mint.make(Mint.Reason.OPERATOR, st.copy()));   // the stage's own goods, said so
                    Docks.lotForTests(s, st, to, 12);
                }
                for (Ships.Lot l : s.cargo) l.from = at;
                s.dest = to;
                s.departAt = level.getGameTime() + 10_000_000L;
                Ships.dirty();
                return "loading " + s.name + " for " + Villages.name(to) + ": " + s.cargo.size() + " lots";
            }
            case "go" -> {
                Ships.Ship s = brig != null && brig.state == Ships.State.MOORED ? brig : big;
                if (s == null) return "no ship moored";
                HarbourConfig.movementForTests(true);
                s.departAt = level.getGameTime();
                return "she sails when loaded: " + Docks.doing(level, s);
            }
            case "arrive" -> {
                for (Ships.Ship s : Ships.of(level, id)) {
                    if (s.state != Ships.State.AT_SEA || s.calling) continue;
                    HarbourConfig.movementForTests(true);
                    s.arriveAt = level.getGameTime();
                    Ships.tick(level, s);
                    return "sighted: " + s.name + " " + s.state + " for " + (s.dest == null ? "-" : Villages.name(s.dest));
                }
                return "nothing at sea";
            }
            case "crane" -> {
                Ships.Ship s = brig != null && brig.state == Ships.State.MOORED && brig.berth == 0 ? brig : big;
                if (s == null) return "no ship";
                for (int i = 0; i < 8; i++) Docks.lotForTests(s, new ItemStack(i % 2 == 0 ? Items.WHEAT : Items.OAK_LOG, 64), UUID.randomUUID(), 10);
                return "cargo on the wharf for " + s.name;
            }
            case "deck", "lower", "hold", "cabin", "quarterdeck", "galley" -> {
                if (big == null || !big.blocks()) return "no merchantman moored";
                int[] at = big.plan().stands.get(scene);
                if (at == null) return "no " + scene;
                BlockPos f = Ships.place(big, at[0], at[1], at[2]);
                p.teleportTo(level, f.getX() + 0.5, f.getY() + 0.05, f.getZ() + 0.5, p.getYRot(), p.getXRot());
                return "aboard: " + scene;
            }
            default -> {
                return "scenes: build quay sister sail passage in launch yard crane deck lower hold cabin quarterdeck galley";
            }
        }
    }

    @Nullable
    static Ships.Ship first(ServerLevel level, UUID town, ShipClass k) {
        for (Ships.Ship s : Ships.of(level, town)) if (s.kind == k && s.state != Ships.State.WRECKED) return s;
        return null;
    }

    /**
     * A sister port down the coast: the staged town's coast carried on 260 blocks south of it, its water joined to the
     * staged harbour's, a second town founded there with its stone quay and a brig. (Run "build" or "quay" first, standing
     * where you stood then.)
     */
    static String sister(ServerLevel level, ServerPlayer p) {
        if (STAGED == null) return "stage a port first";
        UUID home = STAGED;
        BlockPos at = p.blockPosition();
        int y = level.getSeaLevel();
        // The water between the two coasts.
        for (int cx = (at.getX() + 30) >> 4; cx <= (at.getX() + 260) >> 4; cx++) for (int cz = (at.getZ() + 100) >> 4; cz <= (at.getZ() + 160) >> 4; cz++) level.getChunk(cx, cz);
        for (int x = at.getX() - 70; x <= at.getX() + 260; x++) {
            for (int z = at.getZ() + 100; z <= at.getZ() + 160; z++) {
                boolean land = x <= at.getX() + 29;
                for (int dy = -8; dy < 96; dy++) {
                    BlockState want = land ? (dy < -4 ? null : dy < -1 ? Blocks.DIRT.defaultBlockState() : dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState())
                        : (dy < -7 ? null : dy < -6 ? Blocks.GRAVEL.defaultBlockState() : dy < -5 ? Blocks.SAND.defaultBlockState() : dy < 0 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState());
                    if (want == null) continue;
                    BlockPos q = new BlockPos(x, y + dy, z);
                    if (!level.getBlockState(q).equals(want)) level.setBlock(q, want, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
        BlockPos was = p.blockPosition();
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 260.5, p.getYRot(), p.getXRot());
        String said = build(level, p, true);
        UUID sis = STAGED;
        // Her berths left free for the staged port's ships to come in to.
        if (sis != null && !sis.equals(home)) {
            Ships.Book book = Ships.book(level);
            for (Ships.Ship o : new java.util.ArrayList<>(Ships.of(level, sis))) {
                if (o.state != Ships.State.MOORED || book == null) continue;
                ShipCrew.discard(level, o);
                ShipPlace.remove(level, o.plan(), o.origin, o.bow, o.surface);
                book.ships.remove(o.id);
            }
            Ships.dirty();
        }
        STAGED = home;
        p.teleportTo(level, was.getX() + 0.5, was.getY(), was.getZ() + 0.5, p.getYRot(), p.getXRot());
        return "sister port: " + said + (sis != null && !sis.equals(home) ? " (" + Villages.name(sis) + ")" : "");
    }

    /** The coast laid out at the player, the town founded, the harbour built, the ships put in. */
    static String build(ServerLevel level, ServerPlayer p, boolean top) {
        BlockPos at = p.blockPosition();
        int y = level.getSeaLevel();
        int x0 = at.getX() - 70, x1 = at.getX() + 29, sx1 = at.getX() + 260, z0 = at.getZ() - 100, z1 = at.getZ() + 100;
        for (int cx = x0 >> 4; cx <= sx1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) level.getChunk(cx, cz);
        for (int x = x0; x <= sx1; x++) {
            for (int z = z0; z <= z1; z++) {
                boolean land = x <= x1;
                for (int dy = -8; dy < 96; dy++) {
                    BlockPos q = new BlockPos(x, y + dy, z);
                    BlockState want;
                    if (land) want = dy < -4 ? null : dy < -1 ? Blocks.DIRT.defaultBlockState() : dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
                    else want = dy < -7 ? null : dy < -6 ? Blocks.GRAVEL.defaultBlockState() : dy < -5 ? Blocks.SAND.defaultBlockState()
                        : dy < 0 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                    if (want == null) continue;
                    if (!level.getBlockState(q).equals(want)) level.setBlock(q, want, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
        // The town, its folk, a few of its houses behind the bank.
        BlockPos heart = new BlockPos(at.getX() - 32, y, at.getZ());
        com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        Villages.Village v = Villages.nearest(level, heart, 16);
        if (v == null) return "no town founded";
        UUID id = v.id();
        STAGED = id;
        for (int i = 1; i < 24; i++) {
            VillageFolkEntity f = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, heart.offset(-4 - i % 6, 0, -8 + i / 2), 0.0F);
            if (f != null) f.setAgeForTests(24 + i);
        }
        Villages.ageForTests(id, Villages.Age.IRON);
        String[] houses = { "house", "house2", "tavern", "house2" };
        for (int i = 0; i < houses.length; i++) {
            BlockPos site = heart.offset(-14 - (i % 2) * 14, 0, -36 + (i / 2) * 26);
            com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, houses[i], site, Direction.EAST, 13,
                com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            Ledger.built(id, houses[i], site, Direction.EAST);
        }
        if (Harbours.surveyForTests(level, v) == null) return "no shore: " + Ledger.note(id, "tw.shore");
        Harbours.officeForTests(level, v);
        Harbours.lightForTests(level, v);
        Ledger.addCoins(id, 3000);
        BlockPos c = heart.offset(-2, 0, 6);
        level.setBlock(c, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, c);
        if (level.getBlockEntity(c) instanceof Container box) {
            box.setItem(0, new ItemStack(Items.STONE_BRICKS, 64));
            box.setItem(1, new ItemStack(Items.STONE_BRICKS, 64));
            box.setItem(2, new ItemStack(Items.OAK_PLANKS, 64));
            box.setItem(3, new ItemStack(Items.COAL, 32));
        }
        Villages.forgetStock();
        TownJobs.instantForTests(true);
        for (int i = 0; i < 20 && !Harbours.pierDone(id); i++) Harbours.layPierForTests(level, v, 40);
        if (Port.surveyForTests(level, id) == null) {
            TownJobs.instantForTests(false);
            return "no room for a port: " + Ledger.note(id, Port.WHY);
        }
        Port.buildNowForTests(level, v, Port.Tier.QUAY);
        if (top) Port.buildNowForTests(level, v, Port.Tier.PORT);
        TownJobs.instantForTests(false);
        Ships.Ship big = top ? Ships.mooredForTests(level, id, ShipClass.MERCHANTMAN, 0) : null;
        Ships.Ship brig = Ships.mooredForTests(level, id, ShipClass.BRIG, top ? 1 : 0);
        if (big != null) {
            ItemStack[] cargo = { new ItemStack(Items.WHEAT, 64), new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.OAK_LOG, 64),
                new ItemStack(Items.WHITE_WOOL, 64), new ItemStack(Items.COD, 64), new ItemStack(Items.BOOK, 32), new ItemStack(Items.GLASS, 64) };
            int i = 0;
            for (BlockPos hp : Ships.holdPlaces(big)) {
                if (level.getBlockEntity(hp) instanceof Container box) {
                    for (int k = 0; k < 6; k++) box.setItem(k * 4, cargo[(i + k) % cargo.length].copy());
                    box.setChanged();
                }
                i++;
            }
        }
        String[] why = new String[1];
        Ships.Ship yard = Shipyard.order(level, id, top ? ShipClass.BRIG : ShipClass.CUTTER, null, why);
        if (yard != null) {
            Ledger.note(id, Shipyard.FUND + yard.id, "100000");
            TownJobs.instantForTests(true);
            Shipyard.work(level, v, yard, Shipyard.stepsForTests(yard) * 45 / 100);
            TownJobs.instantForTests(false);
        }
        return "built at " + Villages.name(id) + ": " + Port.tier(id).label + "; " + (big == null ? "" : big.name + " (merchantman), ")
            + (brig == null ? "" : brig.name + " (brig), ") + (yard == null ? "no slip: " + why[0] : yard.name + " on the slip");
    }
}
