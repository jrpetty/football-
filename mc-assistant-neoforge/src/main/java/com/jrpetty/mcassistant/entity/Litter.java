package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.Guard;
import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * [smooth113] What lies about where nobody is. Five towns at work had eight hundred things on the ground, saplings, sticks and apples out of
 * felled trees' crowns nearly all of them, and two hundred orbs of experience down their mines, each looked at twenty times a
 * second for the five minutes it takes to rot: a sixth of all the server did.
 * <ul>
 * <li><b>Litter.</b> Out of every player's sight, what a crown let fall lies in piles and not one by one: a sapling, a stick or an apple at
 *     rest on the ground goes to the like of it within a few steps. Not one is lost or made, and whoever comes for them finds them.</li>
 * <li><b>Orbs.</b> Experience is a player's. A folk that breaks an ore learns by its own books (FolkSkills), so with no player anywhere near
 *     there are no orbs strewn. With one by, they fall as ever, and are the player's to pick up.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Litter {

    private Litter() {}

    /** Nothing is touched with a player this near. */
    private static final double SEEN = 48.0;
    /** How often it is looked at, how long a thing has lain there first, and how far apart two of a kind may lie to be one pile. */
    private static final int EVERY = 100, LAIN = 200;
    private static final double APART = 8.0, LEVEL = 4.0;

    @SubscribeEvent
    public static void onDrops(BlockDropsEvent e) {
        if (e.getDroppedExperience() <= 0 || !(e.getBreaker() instanceof AssistantEntity)) return;
        if (!seen(e.getLevel(), e.getPos().getX() + 0.5, e.getPos().getY() + 0.5, e.getPos().getZ() + 0.5)) e.setDroppedExperience(0);
    }

    @SubscribeEvent
    public static void onTick(LevelTickEvent.Post e) {
        if (e.getLevel() instanceof ServerLevel level && level.getGameTime() % EVERY == 57) Guard.run("the litter", () -> pile(level));
    }

    private static boolean seen(ServerLevel level, double x, double y, double z) {
        return level.hasNearbyAlivePlayer(x, y, z, SEEN);
    }

    private static boolean litter(ItemEntity i) {
        ItemStack s = i.getItem();
        return (s.is(ItemTags.SAPLINGS) || s.is(Items.STICK) || s.is(Items.APPLE)) && i.isAlive() && i.onGround() && !i.isInWater()
            && i.getAge() >= LAIN && i.getOwner() == null && s.getCount() < s.getMaxStackSize();
    }

    /** Everything of the sort lying about in a world, put into piles where no player is by; returns how many fewer things lie there. */
    public static int pile(ServerLevel level) {
        List<ItemEntity> all = new ArrayList<>(level.getEntities(EntityType.ITEM, Litter::litter));
        if (all.size() < 2) return 0;
        all.sort(Comparator.comparingInt(ItemEntity::getAge));                 // (the last to fall is the pile the older go to, as in the game's own way of it)
        List<ItemEntity> piles = new ArrayList<>();
        int fewer = 0;
        for (ItemEntity i : all) {
            ItemEntity to = null;
            for (ItemEntity p : piles) {
                double dx = p.getX() - i.getX(), dz = p.getZ() - i.getZ();
                if (dx * dx + dz * dz > APART * APART || Math.abs(p.getY() - i.getY()) > LEVEL || !ItemEntity.areMergable(p.getItem(), i.getItem())) continue;
                to = p;
                break;
            }
            if (to == null) {
                if (!seen(level, i.getX(), i.getY(), i.getZ())) piles.add(i);
                continue;
            }
            ItemStack more = to.getItem().copy();
            more.grow(i.getItem().getCount());
            to.setItem(more);
            i.discard();
            fewer++;
        }
        return fewer;
    }
}
