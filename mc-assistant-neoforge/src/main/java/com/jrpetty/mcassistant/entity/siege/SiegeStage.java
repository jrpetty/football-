package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.Locale;

/**
 * [siege] Operator staging for filming and testing the engines (permission level 2; never for players): put one up, aim it,
 * wind it with stand-in hands (so the winch turns with nobody stood at it), make it ready, fire it, set a ram on a gate, have
 * the camera follow the next shot, open the aim screen. Each acts on the engine nearest the operator (within 48 blocks).
 * <pre>
 *   siegestage place KIND X Y Z YAW     siegestage aim X Y Z      siegestage wind [HANDS] [SECONDS]
 *   siegestage ready [AMMO]             siegestage fire           siegestage steady
 *   siegestage ram X Y Z [HANDS]        siegestage watch on|off   siegestage open        siegestage stock AMMO N
 *   siegestage wear X Y Z               (how worn the stretch of wall there is)
 *   siegestage load [KIND] [HANDS]      (the loading scene: back to the top of its drill, stocked, its crew serving it)
 * </pre>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class SiegeStage {

    private SiegeStage() {}

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("siegestage").requires(s -> s.hasPermission(2))
            .then(Commands.literal("place").then(Commands.argument("kind", StringArgumentType.word())
                .then(Commands.argument("at", Vec3Argument.vec3()).then(Commands.argument("yaw", FloatArgumentType.floatArg())
                    .executes(SiegeStage::place)))))
            .then(Commands.literal("aim").then(Commands.argument("at", Vec3Argument.vec3()).executes(c -> {
                SiegeEngineEntity en = nearest(c);
                if (en == null) return 0;
                boolean ok = SiegeApi.aim(en, Vec3Argument.getVec3(c, "at"));
                return say(c, ok ? "aimed: " + SiegeApi.predict(en).landing() : "out of reach");
            })))
            .then(Commands.literal("wind").executes(c -> wind(c, 4, 600))
                .then(Commands.argument("hands", IntegerArgumentType.integer(0, 8)).executes(c -> wind(c, IntegerArgumentType.getInteger(c, "hands"), 600))
                    .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                        .executes(c -> wind(c, IntegerArgumentType.getInteger(c, "hands"), IntegerArgumentType.getInteger(c, "seconds") * 20)))))
            .then(Commands.literal("ready").executes(c -> ready(c, null))
                .then(Commands.argument("ammo", StringArgumentType.word()).executes(c -> ready(c, StringArgumentType.getString(c, "ammo")))))
            .then(Commands.literal("fire").executes(c -> {
                SiegeEngineEntity en = nearest(c);
                if (en == null) return 0;
                String no = SiegeEngines.fireForTests(en);
                return say(c, no == null ? "fired" : "can't: " + no);
            }))
            .then(Commands.literal("steady").executes(c -> {
                SiegeEngineEntity en = nearest(c);
                if (en == null) return 0;
                SiegeEngines.steadyForTests(en);
                return say(c, "steady");
            }))
            .then(Commands.literal("stock").then(Commands.argument("ammo", StringArgumentType.word())
                .then(Commands.argument("n", IntegerArgumentType.integer(1, 24)).executes(c -> {
                    SiegeEngineEntity en = nearest(c);
                    if (en == null) return 0;
                    SiegeApi.stock(en, SiegeApi.Ammo.valueOf(StringArgumentType.getString(c, "ammo").toUpperCase(Locale.ROOT)), IntegerArgumentType.getInteger(c, "n"));
                    return say(c, "stocked");
                }))))
            .then(Commands.literal("ram").then(Commands.argument("gate", BlockPosArgument.blockPos()).executes(c -> ram(c, 4))
                .then(Commands.argument("hands", IntegerArgumentType.integer(1, 8)).executes(c -> ram(c, IntegerArgumentType.getInteger(c, "hands"))))))
            .then(Commands.literal("watch").then(Commands.argument("on", StringArgumentType.word()).executes(c -> {
                SiegeEngineEntity en = nearest(c);
                if (en == null || !(c.getSource().getEntity() instanceof ServerPlayer p)) return 0;
                en.watchers.remove(p.getUUID());
                if (StringArgumentType.getString(c, "on").equals("on")) en.watchers.add(p.getUUID());
                return say(c, "watching " + en.watchers.contains(p.getUUID()));
            })))
            .then(Commands.literal("crew").then(Commands.argument("n", IntegerArgumentType.integer(1, 8)).executes(c -> {
                SiegeEngineEntity en = nearest(c);
                if (en == null) return 0;
                int n = IntegerArgumentType.getInteger(c, "n");
                ServerLevel level = c.getSource().getLevel();
                java.util.List<com.jrpetty.mcassistant.entity.VillageFolkEntity> idle = level.getEntitiesOfClass(
                    com.jrpetty.mcassistant.entity.VillageFolkEntity.class, en.getBoundingBox().inflate(220),
                    f -> f.isAlive() && !f.isBaby() && !SiegeCrews.isCrew(f.getUUID()));
                if (idle.size() < n) {
                    // A camp of folk raised behind the engine, to crew it (they walk to their posts).
                    double r = Math.toRadians(en.getYRot());
                    BlockPos camp = BlockPos.containing(en.getX() + Math.sin(r) * 34, en.getY(), en.getZ() - Math.cos(r) * 34);
                    com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raiseParty(level, level.getHeightmapPos(
                        net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, camp), 0, n + 2);
                    idle = level.getEntitiesOfClass(com.jrpetty.mcassistant.entity.VillageFolkEntity.class, en.getBoundingBox().inflate(96),
                        f -> f.isAlive() && !f.isBaby() && !SiegeCrews.isCrew(f.getUUID()));
                }
                idle.sort(Comparator.comparingDouble(f -> f.distanceToSqr(en)));
                int took = SiegeCrews.assign(en, idle.subList(0, Math.min(n, idle.size())));
                return say(c, took + " folk set on its crew");
            })))
            .then(Commands.literal("camp").then(Commands.argument("at", BlockPosArgument.blockPos())
                .then(Commands.argument("n", IntegerArgumentType.integer(1, 12)).executes(c -> {
                    ServerLevel level = c.getSource().getLevel();
                    BlockPos at = BlockPosArgument.getBlockPos(c, "at");
                    int n = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raiseParty(level,
                        level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at), 0,
                        IntegerArgumentType.getInteger(c, "n"));
                    return say(c, "a camp of " + n + " raised at " + at.toShortString());
                }))))
            .then(Commands.literal("order").then(Commands.argument("what", StringArgumentType.word()).executes(c -> {
                SiegeEngineEntity en = nearest(c);
                if (en == null) return 0;
                en.order = SiegeEngineEntity.Order.valueOf(StringArgumentType.getString(c, "what").toUpperCase(Locale.ROOT));
                return say(c, "order " + en.order);
            })))
            .then(Commands.literal("open").executes(c -> {
                SiegeEngineEntity en = nearest(c);
                if (en == null || !(c.getSource().getEntity() instanceof ServerPlayer p)) return 0;
                SiegeEngines.open(p, en);
                return say(c, "opened");
            }))
            .then(Commands.literal("load").executes(c -> load(c, null, 0))
                .then(Commands.argument("kind", StringArgumentType.word()).executes(c -> load(c, StringArgumentType.getString(c, "kind"), 0))
                    .then(Commands.argument("hands", IntegerArgumentType.integer(0, 8))
                        .executes(c -> load(c, StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "hands"))))))
            .then(Commands.literal("wear").then(Commands.argument("at", BlockPosArgument.blockPos()).executes(c -> {
                // How worn the stretch of wall there is, as seen from where the operator stands.
                BlockPos at = BlockPosArgument.getBlockPos(c, "at");
                int w = WallSections.wearAt(c.getSource().getLevel(), at, c.getSource().getPosition().subtract(Vec3.atCenterOf(at)));
                return say(c, w == -1 ? "no wall there" : w == -2 ? "a wall that will not wear (a town at peace's, or too hard)" : w >= 100 ? "breached" : "the stretch is " + w + "% worn");
            }))));
    }

    private static int place(CommandContext<CommandSourceStack> c) {
        Engine k = Engine.valueOf(StringArgumentType.getString(c, "kind").toUpperCase(Locale.ROOT));
        Vec3 at = Vec3Argument.getVec3(c, "at");
        float yaw = FloatArgumentType.getFloat(c, "yaw");
        ServerPlayer p = c.getSource().getEntity() instanceof ServerPlayer sp ? sp : null;
        SiegeEngineEntity en = SiegeEngines.place(c.getSource().getLevel(), k, at, yaw, null, p == null ? null : p.getUUID());
        return say(c, k.title + " placed (" + en.getId() + ")");
    }

    private static int wind(CommandContext<CommandSourceStack> c, int hands, int ticks) {
        SiegeEngineEntity en = nearest(c);
        if (en == null) return 0;
        en.stagedHands = hands;
        en.stagedUntil = c.getSource().getLevel().getGameTime() + ticks;
        String no = SiegeEngines.wind(c.getSource().getLevel(), en, null);
        return say(c, no == null ? "winding with " + hands + " hands" : "can't: " + no);
    }

    private static int ready(CommandContext<CommandSourceStack> c, @Nullable String ammo) {
        SiegeEngineEntity en = nearest(c);
        if (en == null) return 0;
        Ammo a = ammo == null ? en.kind().usual() : Ammo.valueOf(ammo.toUpperCase(Locale.ROOT));
        SiegeEngines.readyForTests(en, a);
        return say(c, "ready with " + a.word);
    }

    private static int ram(CommandContext<CommandSourceStack> c, int hands) {
        SiegeEngineEntity en = nearest(c);
        if (en == null) return 0;
        BlockPos g = BlockPosArgument.getBlockPos(c, "gate");
        en.stagedHands = hands;
        en.stagedUntil = c.getSource().getLevel().getGameTime() + 20 * 600;
        SiegeApi.ram(en, g);
        return say(c, "ram set on " + g.toShortString());
    }

    /**
     * [loading] The loading scene, for filming: the nearest engine (of this kind, if one is named) emptied back to the top
     * of its drill (a cannon rolled back from its last shot, to be run out), its pile and keg stocked, held from firing; its
     * crew (or so many stand-in hands, if no crew) then serve it step by step.
     */
    private static int load(CommandContext<CommandSourceStack> c, @Nullable String kind, int hands) {
        ServerLevel level = c.getSource().getLevel();
        Vec3 at = c.getSource().getPosition();
        Engine want = null;
        if (kind != null && !kind.equals("any")) {
            try {
                want = Engine.valueOf(kind.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException x) {
                c.getSource().sendFailure(Component.literal("no such engine: " + kind));
                return 0;
            }
        }
        Engine wk = want;
        SiegeEngineEntity en = SiegeEngines.all(level).stream().filter(x -> x.position().distanceTo(at) < 48 && (wk == null || x.kind() == wk))
            .min(Comparator.comparingDouble(x -> x.position().distanceTo(at))).orElse(null);
        if (en == null || !en.kind().throwsShot()) {
            c.getSource().sendFailure(Component.literal("no engine that is loaded within 48 blocks"));
            return 0;
        }
        SiegeLoading.reset(en);
        en.setLoaded(null);
        en.setWind(0.0F);
        en.setState(SiegeEngineEntity.State.IDLE);
        en.order = SiegeEngineEntity.Order.HOLD;
        if (en.kind() == Engine.CANNON) {
            en.setBack(1.0F);
            en.powder = Math.max(en.powder, 12);
        }
        Ammo a = en.kind().usual();
        en.pile[a.ordinal()] = Math.max(en.pile[a.ordinal()], 6);
        en.syncPile();
        if (hands > 0) {
            en.stagedHands = hands;
            en.stagedUntil = level.getGameTime() + 20 * 600;
        }
        SiegeLoading.begin(en);
        return say(c, en.kind().title + ": loading from the top (" + SiegeLoading.cycle(en.kind()).length + " steps)");
    }

    @Nullable
    private static SiegeEngineEntity nearest(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        Vec3 at = c.getSource().getPosition();
        SiegeEngineEntity en = SiegeEngines.all(level).stream().filter(x -> x.position().distanceTo(at) < 48)
            .min(Comparator.comparingDouble(x -> x.position().distanceTo(at))).orElse(null);
        if (en == null) c.getSource().sendFailure(Component.literal("no siege engine within 48 blocks"));
        return en;
    }

    private static int say(CommandContext<CommandSourceStack> c, String s) {
        c.getSource().sendSuccess(() -> Component.literal("[siege] " + s), false);
        return 1;
    }
}
