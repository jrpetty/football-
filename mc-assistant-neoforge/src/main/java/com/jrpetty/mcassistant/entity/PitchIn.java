package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.entity.goal.MineGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.level.BlockEvent;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [pitch110] A folk out with a player (one who said "come with me", or one it hired) does what the player is doing, and hands over what it
 * gets.
 * <ul>
 * <li><b>Felling</b>: the player fells a wild tree; it takes the rest of that one, or the next.</li>
 * <li><b>Reaping</b>: the player cuts ripe crops; it takes the ripe ones in the same field, and sows each again from what came off it.</li>
 * <li><b>Digging</b>: the player digs stone or ore; it digs the ore that shows in the walls about them, if its pick is up to it.</li>
 * </ul>
 * Nothing anybody built or planted for the town is touched, and nothing that a player set down. The town's own crops and another's farm it
 * leaves alone, whoever it is out with, and says so. It uses its own tools, works at a folk's pace, stops when the player does, and brings
 * over what it has. A child helps with the crops only. On a shift the player's work is measured, so it is the player's to do.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class PitchIn {

    private PitchIn() {}

    enum Work { FELL, REAP, DIG }

    /** Strokes before it joins in, and how long after the last one the player is still at it (ticks). */
    static final int STROKES = 2, STILL = 300;
    /** How far from the player's own work it looks for some, and from the player it will be. */
    static final int ABOUT = 8, NEAR_ORE = 6, FAR = 18;
    /** Brought over once it has this many, and a square given up on after this long without getting to it (ticks). */
    static final int ARMFUL = 48, GIVE_UP = 160;

    private static final class Doing {
        Work work = Work.FELL;
        int strokes;
        long last;
        BlockPos at = BlockPos.ZERO;
        /** Crops that aren't the player's to take. */
        boolean theirs;
    }

    private static final class Hand {
        final UUID player;
        /** What it has got for them, still in its pack. */
        final Map<Item, Integer> got = new LinkedHashMap<>();
        final Set<Long> no = new HashSet<>();
        @Nullable BlockPos at, last;
        @Nullable Work said;
        int ticks, needed, waited, look, done, bringing;
        long day = -1, wouldnt = -1;
        Hand(UUID player) { this.player = player; }

        int count() {
            int n = 0;
            for (int k : got.values()) n += k;
            return n;
        }
    }

    private static final Map<UUID, Doing> DOING = new ConcurrentHashMap<>();
    private static final Map<UUID, Hand> HANDS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        DOING.clear();
        HANDS.clear();
    }

    // ------------------------------------------------------------------ what the player is at

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (e.isCanceled() || !(e.getPlayer() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level) || p.getAbilities().instabuild) return;
        stroke(level, p, e.getPos(), e.getState());
    }

    static void stroke(ServerLevel level, ServerPlayer p, BlockPos at, BlockState s) {
        Work w = workOf(level, at, s);
        if (w == null || onShift(p, w)) return;
        long now = level.getGameTime();
        Doing d = DOING.computeIfAbsent(p.getUUID(), k -> new Doing());
        if (d.work != w || now - d.last > STILL || now < d.last) d.strokes = 0;
        d.work = w;
        d.strokes++;
        d.last = now;
        d.at = at.immutable();
        d.theirs = w == Work.REAP && !mayReap(level, p, at);
    }

    /** At that work for a wage just now: what is counted is what the player's own hands do. */
    private static boolean onShift(ServerPlayer p, Work w) {
        Shifts.Shift s = Shifts.of(p);
        if (s == null) return false;
        return s.at() == (w == Work.REAP ? ShiftRole.FARM : w == Work.FELL ? ShiftRole.WOOD : ShiftRole.MINE);
    }

    /** Are the crops here this player's to cut: nobody's, or a farm they have a right to? */
    private static boolean mayReap(ServerLevel level, ServerPlayer p, BlockPos at) {
        String owner = Provenance.ownerOf(level, at);
        if (owner == null) return true;
        PlayerFarms.Farm f = owner.startsWith("farm:") ? PlayerFarms.byId(owner.substring(5)) : null;
        return f != null && PlayerFarms.mayHarvest(f, p);
    }

    /** A log of a tree: with leaves about it, or somewhere up the trunk over it. */
    private static boolean trunk(ServerLevel level, BlockPos at) {
        for (int i = 0; i < 24; i++) {
            BlockPos q = at.above(i);
            if (!level.getBlockState(q).is(BlockTags.LOGS)) return false;
            if (BuildGoal.isTreeLog(level, q)) return true;
        }
        return false;
    }

    @Nullable
    private static Work workOf(ServerLevel level, BlockPos at, BlockState s) {
        if (s.getBlock() instanceof CropBlock c) return c.isMaxAge(s) ? Work.REAP : null;
        if (PlayerBlocks.placed(level, at)) return null;
        if (s.is(BlockTags.LOGS)) return trunk(level, at) ? Work.FELL : null;
        return s.is(Tags.Blocks.ORES) || s.is(BlockTags.BASE_STONE_OVERWORLD) ? Work.DIG : null;
    }

    // ------------------------------------------------------------------ the hand

    /** Out with this player: true while it is at work beside them or bringing something over (the walk behind them waits). */
    public static boolean step(VillageFolkEntity f, Player player) {
        if (!(player instanceof ServerPlayer p) || !(f.level() instanceof ServerLevel level) || p.level() != level || f.getTarget() != null) return false;
        Doing d = DOING.get(p.getUUID());
        Hand h = HANDS.get(f.getUUID());
        long now = level.getGameTime();
        boolean on = d != null && d.strokes >= STROKES && now - d.last <= STILL && now >= d.last && f.distanceToSqr(p) < FAR * FAR
            && !(f.isBaby() && d.work != Work.REAP);
        if (!on) {
            if (h == null) return false;
            h.at = null;
            return !h.got.isEmpty() && bring(level, f, p, h);
        }
        if (h == null || !h.player.equals(p.getUUID())) HANDS.put(f.getUUID(), h = new Hand(p.getUUID()));
        if (d.theirs) {                                                          // it won't, and it says so (once a day)
            h.at = null;
            long day = level.getDayTime() / 24000L;
            if (h.wouldnt != day) {
                h.wouldnt = day;
                FolkTalk.speak(f, wont(f));
            }
            return false;
        }
        if (h.bringing > 0 || h.count() >= ARMFUL || f.isPackFull() && h.count() > 0) {
            if (h.bringing == 0) h.bringing = 1;
            if (bring(level, f, p, h)) return true;
        }
        if (f.isPackFull()) return false;
        if (h.at != null && !wants(level, f, p, d, h, h.at)) h.at = null;
        if (h.at == null) {
            if (--h.look > 0) return false;
            h.look = 15;
            h.at = find(level, f, p, d, h);
            h.ticks = h.waited = h.needed = 0;
            if (h.at == null) return false;
        }
        f.stayOn();
        if (h.said != d.work) {
            h.said = d.work;
            FolkTalk.speak(f, word(f, d.work));
        }
        BlockPos at = h.at;
        f.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 30.0F, 30.0F);
        if (!inReach(f, d.work, at)) {
            if (++h.waited > GIVE_UP) {
                h.no.add(at.asLong());
                h.at = null;
                return true;
            }
            if (h.waited % 10 == 1) f.getNavigation().moveTo(at.getX() + 0.5, Math.min(at.getY(), f.getY() + 1.0), at.getZ() + 0.5, 1.1D);
            return true;
        }
        f.getNavigation().stop();
        BlockState s = level.getBlockState(at);
        if (h.needed == 0) {
            if (d.work != Work.REAP) f.equipBestTool(s);
            h.needed = d.work == Work.REAP ? 12 : pace(f, f.workTicksFor(s));
        }
        if (++h.ticks < h.needed) {
            if (h.ticks % 8 == 1) {
                if (d.work != Work.REAP) f.equipBestTool(s);                     // (it puts its tools by when it has a hand free)
                f.swing(InteractionHand.MAIN_HAND);
                f.workHit(at);
            }
            return true;
        }
        if (d.work != Work.REAP) f.equipBestTool(s);
        take(level, f, h, d.work, at, s);
        h.at = null;
        h.look = 4;
        return true;
    }

    /** Hard at it or easy about it: some are. */
    private static int pace(VillageFolkEntity f, int ticks) {
        Social.Life life = f.life();
        return life.has(Social.Trait.HARDWORKING) ? ticks * 85 / 100 : life.has(Social.Trait.EASYGOING) ? ticks * 5 / 4 : ticks;
    }

    private static boolean inReach(VillageFolkEntity f, Work w, BlockPos at) {
        double dx = at.getX() + 0.5 - f.getX(), dz = at.getZ() + 0.5 - f.getZ(), dy = at.getY() + 0.5 - f.getEyeY();
        double flat = dx * dx + dz * dz;
        // (A trunk is brought down from its foot, as far up as a long arm and an axe go.)
        return w == Work.FELL ? flat <= 2.6 * 2.6 && dy <= 26.0 && dy >= -3.0 : flat + dy * dy <= 3.4 * 3.4;
    }

    /** One block taken: what comes off it into its pack, and put down as the player's. */
    private static void take(ServerLevel level, VillageFolkEntity f, Hand h, Work w, BlockPos at, BlockState s) {
        List<ItemStack> drops = Block.getDrops(s, level, at, null, f, f.getMainHandItem());
        if (!level.destroyBlock(at, false, f)) return;
        f.swing(InteractionHand.MAIN_HAND);
        if (w == Work.REAP && s.getBlock() instanceof CropBlock c && level.getBlockState(at.below()).is(Blocks.FARMLAND)) {
            Item seed = c.getCloneItemStack(level, at, s).getItem();
            for (ItemStack st : drops) {
                if (!st.is(seed)) continue;
                st.shrink(1);                                                    // back in the ground it came off
                level.setBlockAndUpdate(at, c.getStateForAge(0));
                break;
            }
        } else f.damageHeldTool();
        h.last = at.immutable();
        PlayerFarms.Farm farm = w == Work.REAP ? PlayerFarms.at(level, at) : null;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(h.player);
        for (ItemStack st : drops) {
            if (st.isEmpty()) continue;
            if (farm != null && p != null) Provenance.tag(st, Provenance.OWN, "farm:" + farm.id, p, farm.name);     // the farm's, as if they had cut it
            Item it = st.getItem();
            int n = st.getCount();
            ItemStack left = f.insertItem(st);
            if (n > left.getCount()) h.got.merge(it, n - left.getCount(), Integer::sum);
            if (!left.isEmpty()) Block.popResource(level, at, left);
        }
        h.done++;
    }

    /** Over to the player with what it has got, and into their hands. True while it is on its way. */
    private static boolean bring(ServerLevel level, VillageFolkEntity f, ServerPlayer p, Hand h) {
        if (f.distanceToSqr(p) > 3.2 * 3.2) {
            if (++h.bringing > 400) {                                            // (it can't get to them: later)
                h.bringing = 0;
                return false;
            }
            if (h.bringing % 10 == 1) f.getNavigation().moveTo(p, 1.1D);
            f.getLookControl().setLookAt(p, 20.0F, 20.0F);
            return true;
        }
        give(level, f, p, h);
        return false;
    }

    private static void give(ServerLevel level, VillageFolkEntity f, ServerPlayer p, Hand h) {
        List<String> what = new ArrayList<>();
        int all = 0;
        for (Map.Entry<Item, Integer> e : h.got.entrySet()) {
            int left = e.getValue(), gave = 0;
            for (ItemStack st : f.getInventoryItems()) {
                if (left <= 0) break;
                if (st.isEmpty() || !st.is(e.getKey())) continue;
                ItemStack part = st.split(Math.min(left, st.getCount()));
                left -= part.getCount();
                gave += part.getCount();
                if (!p.getInventory().add(part)) p.drop(part, false);
            }
            if (gave > 0 && what.size() < 3) what.add(gave + " " + e.getKey().getDescription().getString().toLowerCase(java.util.Locale.ROOT));
            all += gave;
        }
        h.got.clear();
        h.bringing = 0;
        if (all == 0) return;
        f.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, f, net.minecraft.sounds.SoundEvents.ITEM_PICKUP, net.minecraft.sounds.SoundSource.NEUTRAL, 0.4F, 1.0F);
        FolkTalk.speak(f, yours(f, Merchants.list(what)));
        long day = level.getDayTime() / 24000L;
        String name = p.getName().getString();
        if (h.day != day) {
            h.day = day;
            f.persona().feelFor(p.getUUID(), name, 3);
            f.persona().remember(day, "I gave " + name + " a hand " + where(h.said), 4);
            LifeLog.note(f, day, "Gave " + name + " a hand " + where(h.said), null);
        }
    }

    /** Something of a player's still in its pack from the last time they were out together. */
    static boolean owes(VillageFolkEntity f) {
        Hand h = HANDS.isEmpty() ? null : HANDS.get(f.getUUID());
        return h != null && !h.got.isEmpty();
    }

    /** Parted before it could hand it over: it does when they are next within a few steps of each other. */
    static void settle(VillageFolkEntity f, ServerLevel level) {
        Hand h = HANDS.get(f.getUUID());
        if (h == null || f.companionPlayer() != null || f.isSleeping()) return;
        Player p = level.getPlayerByUUID(h.player);
        if (p instanceof ServerPlayer sp && sp.isAlive() && f.distanceToSqr(sp) < 6.0 * 6.0) give(level, f, sp, h);
    }

    // ------------------------------------------------------------------ what there is to do

    @Nullable
    private static BlockPos find(ServerLevel level, VillageFolkEntity f, ServerPlayer p, Doing d, Hand h) {
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;
        // The tree it has begun, to the top, before another: nobody leaves half of one hanging.
        if (d.work == Work.FELL && h.last != null) {
            for (BlockPos q : BlockPos.betweenClosed(h.last.offset(-1, 0, -1), h.last.offset(1, 1, 1))) {
                if (!wants(level, f, p, d, h, q)) continue;
                double far = q.distSqr(h.last);
                if (far < nearest) {
                    nearest = far;
                    best = q.immutable();
                }
            }
            if (best != null) return best;
        }
        Set<Long> field = d.work == Work.REAP ? field(level, d.at) : Set.of();
        int r = d.work == Work.DIG ? NEAR_ORE : ABOUT, down = d.work == Work.FELL ? 4 : d.work == Work.DIG ? 3 : 1, up = d.work == Work.FELL ? 7 : d.work == Work.DIG ? 4 : 1;
        // (The player may be up at the top of their own trunk by now: the next one is begun at its foot.)
        BlockPos from = d.work == Work.DIG ? p.blockPosition() : d.work == Work.FELL ? new BlockPos(d.at.getX(), Math.min(d.at.getY(), p.getBlockY()), d.at.getZ()) : d.at;
        for (BlockPos q : BlockPos.betweenClosed(from.offset(-r, -down, -r), from.offset(r, up, r))) {
            if (d.work == Work.REAP && !field.contains(q.below().asLong())) continue;
            if (!wants(level, f, p, d, h, q)) continue;
            // The lowest of a trunk first, and what is nearest it; not the one under the player's own hands.
            double far = f.distanceToSqr(q.getX() + 0.5, q.getY(), q.getZ() + 0.5) + (q.distSqr(d.at) <= 2 && d.work != Work.FELL ? 12 : 0);
            if (d.work == Work.FELL) far += 9.0 * Math.max(0, q.getY() - from.getY() + down);        // from the foot up
            if (far < nearest && (d.work != Work.REAP || mayReap(level, p, q))) {
                nearest = far;
                best = q.immutable();
            }
        }
        return best;
    }

    /** Is this block one for it: of the kind the player is taking, wild (or in their field), and nobody else's hand on it? */
    private static boolean wants(ServerLevel level, VillageFolkEntity f, ServerPlayer p, Doing d, Hand h, BlockPos q) {
        BlockState s = level.getBlockState(q);
        if (s.isAir() || h.no.contains(q.asLong())) return false;
        if (d.work == Work.REAP) {
            if (!(s.getBlock() instanceof CropBlock c) || !c.isMaxAge(s)) return false;
        } else if (d.work == Work.FELL) {
            if (!s.is(BlockTags.LOGS) || PlayerBlocks.placed(level, q) || !trunk(level, q) || TownTrees.ours(level, q)) return false;
        } else {
            if (!s.is(Tags.Blocks.ORES) || PlayerBlocks.placed(level, q) || !MineGoal.wild(level, q, s) || !shows(level, q) || !upToIt(f, s)) return false;
        }
        if (d.work != Work.REAP) {
            Villages.Village v = Villages.nearest(level, q, Villages.VILLAGE_RANGE);
            if (v != null && Laws.builtBy(level, v, q) != null) return false;
        }
        for (Map.Entry<UUID, Hand> e : HANDS.entrySet()) if (e.getValue() != h && q.equals(e.getValue().at)) return false;
        return true;
    }

    /** Ore in plain sight: air (or a torch, or water) against one of its faces. It goes through no rock to get at any. */
    private static boolean shows(ServerLevel level, BlockPos q) {
        boolean open = false;
        for (Direction d : Direction.values()) {
            BlockState s = level.getBlockState(q.relative(d));
            if (s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return false;             // nobody's idea of help
            open |= s.getCollisionShape(level, q.relative(d)).isEmpty() && s.getFluidState().isEmpty();
        }
        return open;
    }

    /** Has it a pick this ore gives anything up to? */
    private static boolean upToIt(VillageFolkEntity f, BlockState s) {
        if (!s.requiresCorrectToolForDrops() || f.getMainHandItem().isCorrectToolForDrops(s)) return true;
        return f.countMatching(st -> st.isCorrectToolForDrops(s)) > 0;
    }

    /** The field a crop stands in: the farmland joined on to its own. */
    private static Set<Long> field(ServerLevel level, BlockPos crop) {
        Set<Long> out = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        next.add(crop.below());
        out.add(crop.below().asLong());
        while (!next.isEmpty() && out.size() < 400) {
            BlockPos q = next.poll();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = q.relative(d);
                BlockState s = level.getBlockState(n);
                // (Over a furrow of water, too.)
                if (!(s.is(Blocks.FARMLAND) || s.is(Blocks.WATER)) || Math.abs(n.getX() - crop.getX()) > ABOUT || Math.abs(n.getZ() - crop.getZ()) > ABOUT) continue;
                if (out.add(n.asLong())) next.add(n);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ what it says

    private static String where(@Nullable Work w) {
        return w == Work.REAP ? "with the crops" : w == Work.DIG ? "down the mine" : "with the felling";
    }

    private static String word(VillageFolkEntity f, Work w) {
        RandomSource r = f.getRandom();
        if (f.isBaby()) return FolkTalk.pick(r, "I can do this bit!", "I'm helping!", "Can I do these ones?", "Bet I'm quicker than you.", "These are mine. I called them.", "I know how. I've watched.");
        return switch (w) {
            case FELL -> f.countMatching(s -> s.is(net.minecraft.tags.ItemTags.AXES)) == 0 && !f.getMainHandItem().is(net.minecraft.tags.ItemTags.AXES)
                ? FolkTalk.pick(r, "I've no axe on me. I've got hands.", "You could've told me to bring an axe.", "No axe. This'll take a while.", "I'll pull bits off it, shall I?", "Bare hands, then. My own fault.", "Next time I'll bring an axe.")
                : FolkTalk.pick(r, "I'll take this one.", "You do that side.", "Budge over. I'll do the next one.", "Might as well, while I'm stood here.", "I can't watch somebody else work. Give me a trunk.", "Shout if yours is coming my way.",
                    "Go on, then. I'll have this one.");
            case REAP -> FolkTalk.pick(r, "I'll work back towards you.", "I'll take the far row.", "Two of us, we'll be done by dinner.", "I'll sow behind me as I go.", "You cut, I'll cut. We'll meet in the middle.", "Leave that row. I've got it.", "Been a while since I did this for nobody's wage.");
            case DIG -> FolkTalk.pick(r, "There's some in this wall. I'll have it out.", "You missed a bit.", "I'll get what's showing. You keep on.", "Two picks are better than one.", "I'll follow the ore. You follow the tunnel.", "Mind your elbow. I'm going in next to you.",
                "I didn't come down here to hold the light.");
        };
    }

    /** Asked, near enough, to help itself to what belongs to somebody else. */
    private static String wont(VillageFolkEntity f) {
        RandomSource r = f.getRandom();
        if (f.isBaby()) return FolkTalk.pick(r, "Those aren't yours.", "We'll get told off.", "I'm telling.", "That's not our field.", "My mum said not to touch those.", "I'm just going to stand here.");
        return FolkTalk.pick(r, "That's not our field. I'm not touching it.", "Those belong to somebody. You know that, don't you?", "I eat out of that field all winter. No.", "I'll wait here. With my hands where folk can see them.",
            "If anyone asks, I was looking the other way.", "You're on your own with that one.", "I came out for a walk, not a fine.");
    }

    private static String yours(VillageFolkEntity f, String what) {
        RandomSource r = f.getRandom();
        if (f.isBaby()) return FolkTalk.pick(r, "I got you " + what + "!", "Look! " + FolkTalk.cap(what) + "! All me!", "Here! " + FolkTalk.cap(what) + "!", FolkTalk.cap(what) + ". I counted twice.", "These are for you. " + FolkTalk.cap(what) + ".", "Is " + what + " a lot? It felt like a lot.");
        return FolkTalk.pick(r, "Here. " + FolkTalk.cap(what) + ". Yours.", FolkTalk.cap(what) + ". Hold your arms out.", "That's " + what + " from my side.", "Take this off me, will you? " + FolkTalk.cap(what) + ".",
            FolkTalk.cap(what) + ". Don't say I never gave you anything.", "I make that " + what + ". Count it if you like.", "There you go, " + what + ". My back can bill you.", what.isEmpty() ? "Here." : "All yours: " + what + ".");
    }

    // ------------------------------------------------------------------ for the tests

    public static void strokeForTests(ServerLevel level, ServerPlayer p, BlockPos at, BlockState s) { stroke(level, p, at, s); }

    public static boolean wouldntForTests(VillageFolkEntity f) {
        Hand h = HANDS.get(f.getUUID());
        return h != null && h.wouldnt >= 0;
    }

    /** What it has in hand for them, and how far through bringing it over it is. */
    public static String handForTests(VillageFolkEntity f) {
        Hand h = HANDS.get(f.getUUID());
        Doing d = h == null ? null : DOING.get(h.player);
        return h == null ? "nothing" : (d == null ? "" : "the player's last stroke " + (f.level().getGameTime() - d.last) + " ago, ") + (f.getTarget() == null ? "" : "after " + f.getTarget().getName().getString() + ", ") + h.done + " done, " + h.got + ", bringing " + h.bringing + ", at " + h.at + ", holding " + f.getMainHandItem() + (f.isPackFull() ? ", pack full" : "");
    }

    public static int doneForTests(VillageFolkEntity f) {
        Hand h = HANDS.get(f.getUUID());
        return h == null ? 0 : h.done;
    }
}
