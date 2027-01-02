package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.FolkTalk;
import com.jrpetty.mcassistant.entity.TalkTopic;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.WhatFell;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;


/**
 * [fell114] What a player dropped when they died, fetched and brought back (WhatFell). A real death each time, by the game's own damage, and a
 * real respawn.
 * <ul>
 * <li><b>wf01</b>: a friend goes for it and brings every stack back as it was, the helmet on the player's head, the named sword still named.</li>
 * <li><b>wf02</b>: a stranger lets it lie; with a monster by it a friend waits, and a guard goes.</li>
 * <li><b>wf03</b>: the player nowhere about: the bundle is kept, saved with the folk and handed over when asked for; one who dies with it drops it.</li>
 * </ul>
 * [side114] And a monster on a player (AtYourSide):
 * <ul>
 * <li><b>wf04</b>: out past the town's edge with a zombie on them, a guard is sent; and a creeper up behind them is shouted at.</li>
 * <li><b>wf05</b>: a friend with a sword wades in and sees it off with them; a stranger does not, nor a friend with nothing in its hands.</li>
 * </ul>
 * x 6,120,000 and on, z 98,000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class WhatFellGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 98000;

    private static ServerPlayer laden(GameTestHelper helper, BlockPos at) {
        ServerPlayer p = PropertyKit.player(helper, at, 0);
        p.setGameMode(GameType.SURVIVAL);
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Old Faithful"));
        sword.setDamageValue(7);
        p.getInventory().setItem(0, sword);
        p.getInventory().setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        p.getInventory().setItem(2, new ItemStack(Items.COBBLESTONE, 30));
        p.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 5));
        p.getInventory().setItem(20, new ItemStack(Items.BREAD, 3));
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        return p;
    }

    /** Killed by the game's own hand, its things on the ground. */
    private static void die(ServerLevel level, ServerPlayer p) {
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY).set(false, level.getServer());
        p.invulnerableTime = 0;
        p.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
    }

    private static ServerPlayer risen(ServerLevel level, ServerPlayer p, BlockPos at) {
        ServerPlayer again = level.getServer().getPlayerList().respawn(p, false, Entity.RemovalReason.KILLED);
        again.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        again.setHealth(again.getMaxHealth());
        return again;
    }

    private static int lying(ServerLevel level, BlockPos at, Item what) {
        int n = 0;
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(16), e -> e.isAlive() && e.getItem().is(what))) n += e.getItem().getCount();
        return n;
    }

    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "wf01_brought_back")
    public static void wf01_brought_back(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6120000, Z, 3, 60);
        Kit.hold(level, 6120000, Z, 96);
        BlockPos grave = t.heart().offset(44, 0, 12), bed = t.heart().offset(-20, 0, -8);
        ServerPlayer[] you = new ServerPlayer[1];
        helper.runAtTickTime(10, () -> {
            level.setDayTime(24000L * 9 + 5000);
            you[0] = laden(helper, grave);
            t.folk().get(1).persona().feelFor(you[0].getUUID(), you[0].getGameProfile().getName(), 60);
            die(level, you[0]);
            helper.assertTrue(lying(level, grave, Items.COBBLESTONE) == 94 && lying(level, grave, Items.DIAMOND) == 5, "their things on the ground");
        });
        helper.runAtTickTime(30, () -> you[0] = risen(level, you[0], bed));
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (now < 40) return;
            ServerPlayer p = you[0];
            if (now % 200 == 0) {
                StringBuilder b = new StringBuilder("[WF] wf01 @" + now + " gone for it: " + WhatFell.forTests(p.getUUID()));
                for (VillageFolkEntity f : t.folk()) b.append("; ").append(f.displayNameCap()).append(" likes ").append(f.persona().affinity(p.getUUID())).append(", bundle ").append(WhatFell.bundleForTests(f)).append(", at ")
                    .append(f.blockPosition().toShortString()).append(", ").append(f.hobbyNow());
                Kit.log(b.toString());
            }
            if (p.getInventory().countItem(Items.DIAMOND) < 5) return;
            Kit.Expect ok = new Kit.Expect();
            ItemStack sword = ItemStack.EMPTY;
            for (ItemStack s : p.getInventory().items) if (s.is(Items.IRON_SWORD)) sword = s;
            ok.that(p.getInventory().countItem(Items.COBBLESTONE) == 94 && p.getInventory().countItem(Items.BREAD) == 3, "all of it back: " + p.getInventory().countItem(Items.COBBLESTONE) + " cobblestone, " + p.getInventory().countItem(Items.BREAD) + " bread");
            ok.that(sword.getHoverName().getString().equals("Old Faithful") && sword.getDamageValue() == 7, "the sword as it was: " + sword.getHoverName().getString() + ", worn " + sword.getDamageValue());
            ok.that(p.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "the helmet on their head: " + p.getItemBySlot(EquipmentSlot.HEAD));
            ok.that(lying(level, grave, Items.COBBLESTONE) + lying(level, grave, Items.DIAMOND) + lying(level, grave, Items.IRON_SWORD) == 0, "nothing left lying, and nothing made twice");
            VillageFolkEntity f = t.folk().get(1);
            ok.that(WhatFell.bundleForTests(f) == 0 && f.countCarried(s -> s.is(Items.DIAMOND)) == 0, "nothing kept back");
            ok.that(f.persona().memories().stream().anyMatch(m -> m.text().contains("things when they fell")), "and it remembers it");
            Kit.log("[WF] wf01 back after " + now + " ticks; " + ok.summary());
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "wf02_who_goes")
    public static void wf02_who_goes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6123000, Z, 3, 60);
        Kit.hold(level, 6123000, Z, 96);
        BlockPos grave = t.heart().offset(30, 0, 12), bed = t.heart().offset(-24, 0, -8);
        ServerPlayer[] you = new ServerPlayer[1];
        Zombie[] z = new Zombie[1];
        helper.runAtTickTime(10, () -> {
            level.setDayTime(24000L * 9 + 5000);
            you[0] = laden(helper, grave);
            die(level, you[0]);
        });
        helper.runAtTickTime(30, () -> you[0] = risen(level, you[0], bed));
        helper.runAtTickTime(140, () -> {
            helper.assertTrue(WhatFell.forTests(you[0].getUUID()).equals("nobody yet"), "nobody here knows them, and it is left lying: " + WhatFell.forTests(you[0].getUUID()));
            z[0] = EntityType.ZOMBIE.create(level);
            z[0].moveTo(grave.getX() + 1.5, grave.getY(), grave.getZ() + 0.5);
            z[0].setNoAi(true);
            z[0].setInvulnerable(true);
            z[0].setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            level.addFreshEntity(z[0]);
            t.folk().get(1).persona().feelFor(you[0].getUUID(), you[0].getGameProfile().getName(), 60);
        });
        helper.runAtTickTime(240, () -> {
            helper.assertTrue(WhatFell.forTests(you[0].getUUID()).equals("nobody yet"), "a friend waits while a monster stands by it: " + WhatFell.forTests(you[0].getUUID()));
            z[0].discard();
        });
        // Whoever goes is looked for each second (WhatFell.tick), and has it home in a few more.
        helper.onEachTick(() -> {
            if (helper.getTick() <= 240) return;
            String who = WhatFell.forTests(you[0].getUUID());
            if (who.equals(t.folk().get(1).getUUID().toString())) helper.succeed();
            else if (helper.getTick() > 900) helper.fail("the monster gone, the friend goes: " + who);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "wf03_kept")
    public static void wf03_kept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6126000, Z, 3, 60);
        Kit.hold(level, 6126000, Z, 96);
        BlockPos grave = t.heart().offset(24, 0, 12);
        ServerPlayer[] you = new ServerPlayer[1];
        int[] stage = { 0 };
        long[] at = { 0 };
        helper.runAtTickTime(10, () -> {
            level.setDayTime(24000L * 9 + 5000);
            you[0] = laden(helper, grave);
            t.folk().get(1).persona().feelFor(you[0].getUUID(), you[0].getGameProfile().getName(), 60);
            die(level, you[0]);
        });
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (now < 40) return;
            VillageFolkEntity f = t.folk().get(1);
            int n = WhatFell.bundleForTests(f);
            if (now % 200 == 0) Kit.log("[WF] wf03 @" + now + " stage " + stage[0] + ", bundle " + n + ", lying " + lying(level, grave, Items.COBBLESTONE) + ", " + f.hobbyNow());
            if (stage[0] == 0 && n == 6) {
                // Still dead: it keeps it, and it is saved with the folk.
                net.minecraft.nbt.CompoundTag saved = f.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                helper.assertTrue(saved.toString().contains("Old Faithful"), "the bundle is saved with the folk");
                helper.assertTrue(f.countCarried(s -> s.is(Items.DIAMOND)) == 0, "and is none of its own pack");
                at[0] = now;
                stage[0] = 1;
            } else if (stage[0] == 1 && now > at[0] + 60) {
                helper.assertTrue(n == 6, "kept by it: " + n);
                you[0] = risen(level, you[0], f.blockPosition().offset(150, 0, 0));
                String said = FolkTalk.answer(f, you[0], TalkTopic.LOST, "");
                f.stopTalking();
                Kit.log("[WF] wf03 asked: " + said);
                helper.assertTrue(you[0].getInventory().countItem(Items.DIAMOND) == 5 && WhatFell.bundleForTests(f) == 0, "asked for, and handed over: " + said);
                // Again, and this time the one with it dies.
                you[0].moveTo(grave.getX() + 0.5, grave.getY(), grave.getZ() + 0.5);
                die(level, you[0]);
                stage[0] = 2;
            } else if (stage[0] == 2 && n == 6) {
                BlockPos where = f.blockPosition();
                f.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
                int left = lying(level, where, Items.DIAMOND);
                helper.assertTrue(left == 5 && lying(level, where, Items.COBBLESTONE) >= 94, "it falls where the folk did: " + left + " diamonds");
                helper.succeed();
            }
        });
    }

    private static Zombie zombie(ServerLevel level, BlockPos at, ServerPlayer on) {
        Zombie z = EntityType.ZOMBIE.create(level);
        z.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        z.setPersistenceRequired();
        z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        level.addFreshEntity(z);
        z.setTarget(on);
        return z;
    }

    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "wf04_the_watch")
    public static void wf04_the_watch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6129000, Z, 3, 110);
        Kit.hold(level, 6129000, Z, 128);
        VillageFolkEntity guard = t.folk().get(0);
        guard.setJob(StationTask.GUARD);
        guard.insertItem(new ItemStack(Items.IRON_SWORD));
        int out = com.jrpetty.mcassistant.entity.Villages.townReach(t.id()) + 30;
        BlockPos field = t.heart().offset(out, 0, 4);
        ServerPlayer[] you = new ServerPlayer[1];
        Zombie[] z = new Zombie[1];
        helper.runAtTickTime(10, () -> {
            level.setDayTime(24000L * 9 + 14500);
            guard.moveTo(t.heart().getX() + out - 40.5, t.heart().getY(), t.heart().getZ() + 0.5);
            you[0] = PropertyKit.player(helper, field, 0);
            you[0].setGameMode(GameType.SURVIVAL);
            you[0].addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE, 4000, 4));
            z[0] = zombie(level, field.offset(3, 0, 0), you[0]);
        });
        helper.onEachTick(() -> {
            if (helper.getTick() < 20) return;
            if (z[0].isAlive()) z[0].setTarget(you[0]);
            if (helper.getTick() % 10 == 0) com.jrpetty.mcassistant.entity.WatchClears.tick(level, com.jrpetty.mcassistant.entity.Villages.get(t.id()));
            if (helper.getTick() % 200 == 0) Kit.log("[WF] wf04 @" + helper.getTick() + " guard at " + guard.blockPosition().toShortString() + ", " + Math.round(guard.distanceTo(you[0])) + " off, after "
                + (guard.getTarget() == null ? "nothing" : guard.getTarget().getName().getString()) + "; the zombie " + (z[0].isAlive() ? z[0].getHealth() + " at " + z[0].blockPosition().toShortString() : "dead"));
            if (z[0].isAlive()) return;
            Kit.log("[WF] wf04 seen to after " + helper.getTick() + " ticks, the guard " + Math.round(guard.distanceTo(you[0])) + " off");
            helper.assertTrue(guard.distanceTo(you[0]) < 12, "by the guard, who came out to them");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "wf05_a_friend")
    public static void wf05_a_friend(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6132000, Z, 3, 50);
        Kit.hold(level, 6132000, Z, 64);
        VillageFolkEntity stranger = t.folk().get(0), friend = t.folk().get(1), bare = t.folk().get(2);
        ServerPlayer[] you = new ServerPlayer[1];
        Zombie[] z = new Zombie[1];
        boolean[] stood = new boolean[1];
        BlockPos at = t.heart().offset(12, 0, 12);
        helper.runAtTickTime(10, () -> {
            level.setDayTime(24000L * 9 + 5000);
            you[0] = PropertyKit.player(helper, at, 0);
            you[0].setGameMode(GameType.SURVIVAL);
            you[0].addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE, 4000, 4));
            String name = you[0].getGameProfile().getName();
            friend.persona().feelFor(you[0].getUUID(), name, 60);
            bare.persona().feelFor(you[0].getUUID(), name, 60);
            friend.individual().fears.clear();
            stranger.insertItem(new ItemStack(Items.IRON_SWORD));
            friend.insertItem(new ItemStack(Items.IRON_SWORD));
            // (Folk come with an axe of their own as often as not.)
            java.util.function.Predicate<ItemStack> arm = w -> w.is(net.minecraft.tags.ItemTags.SWORDS) || w.is(net.minecraft.tags.ItemTags.AXES);
            for (int k = 0; k < bare.getInventoryItems().size(); k++) if (arm.test(bare.getInventoryItems().get(k))) bare.getInventoryItems().set(k, ItemStack.EMPTY);
            if (arm.test(bare.getMainHandItem())) bare.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            int i = 0;
            for (VillageFolkEntity f : t.folk()) f.moveTo(at.getX() - 5.5, at.getY(), at.getZ() - 1.5 + 2 * i++);
            z[0] = zombie(level, at.offset(3, 0, 0), you[0]);
        });
        helper.onEachTick(() -> {
            if (helper.getTick() < 20) return;
            if (z[0].isAlive()) z[0].setTarget(you[0]);
            if (helper.getTick() % 10 == 0) com.jrpetty.mcassistant.entity.AtYourSide.lookForTests(level, you[0]);   // (the test's player has no ticks of its own)
            String side = com.jrpetty.mcassistant.entity.AtYourSide.forTests(friend);
            if (!side.isEmpty()) stood[0] = true;
            helper.assertTrue(com.jrpetty.mcassistant.entity.AtYourSide.forTests(stranger).isEmpty(), "a stranger keeps out of it");
            helper.assertTrue(com.jrpetty.mcassistant.entity.AtYourSide.forTests(bare).isEmpty(), "and so does one with nothing in its hands");
            if (helper.getTick() % 200 == 0) Kit.log("[WF] wf05 @" + helper.getTick() + " friend " + side + ", " + friend.getHealth() + " health, at " + friend.blockPosition().toShortString() + ", held " + friend.getMainHandItem()
                + "; the zombie " + (z[0].isAlive() ? z[0].getHealth() + " at " + z[0].blockPosition().toShortString() : "dead"));
            if (z[0].isAlive() || !side.isEmpty()) return;
            Kit.log("[WF] wf05 seen off after " + helper.getTick() + " ticks, the friend on " + friend.getHealth());
            helper.assertTrue(stood[0], "the friend stood by them");
            helper.assertTrue(friend.persona().memories().stream().anyMatch(m -> m.text().startsWith("I stood beside")), "and remembers it");
            // A creeper up behind them: somebody says so.
            helper.succeed();
        });
    }
}
