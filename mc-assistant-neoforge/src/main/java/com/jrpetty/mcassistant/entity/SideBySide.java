package com.jrpetty.mcassistant.entity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;

/**
 * [care105] A player doing a folk's own work beside it, hired or not: cutting ripe crops by a farmer, felling by a woodcutter, digging
 * stone or ore by a miner, landing fish by a fisher. The folk sees it. It has a word to say, works the quicker for the company
 * ({@link #workPercent}), thinks the better of them (so much a day), shares its dinner if they keep at it, and once they plainly know the
 * work it tells them of a place going at the trade, if there is one.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class SideBySide {

    private SideBySide() {}

    /** Beside it: this near. A stretch of work is broken off by this long without a stroke (ticks). */
    static final double NEAR = 12.0;
    static final int BREAK = 1200;
    /** Strokes to the first word, to being thought the better of, to a share of its dinner, and to being told of a place. */
    static final int WORD = 8, GOOD = 24, DINNER = 60, PLACE = 110;
    /** How much quicker a folk is for the company, and for how long after (ticks). */
    static final int LIFT = 12, LASTS = 1800;

    private static final class Stretch {
        StationTask trade = StationTask.NONE;
        int strokes;
        long last, day = -1;
        /** What has been done of it today: 1 a word, 2 thought the better of, 4 dinner, 8 told of a place. */
        int done;
    }

    private static final Map<UUID, Stretch> STRETCHES = new ConcurrentHashMap<>();
    /** Folk with company at their work: the game time it wears off. */
    private static final Map<UUID, Long> LIFTED = new ConcurrentHashMap<>();

    public static void resetForTests() {
        STRETCHES.clear();
        LIFTED.clear();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (e.isCanceled() || !(e.getPlayer() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level) || p.getAbilities().instabuild) return;
        StationTask t = trade(level, e.getPos(), e.getState());
        if (t != StationTask.NONE) stroke(level, p, t);
    }

    @SubscribeEvent
    public static void onFished(ItemFishedEvent e) {
        if (!e.isCanceled() && e.getEntity() instanceof ServerPlayer p) for (int i = 0; i < 4; i++) stroke(p.serverLevel(), p, StationTask.FISH);      // a fish is slower than a stone
    }

    /** Whose work that is. */
    static StationTask trade(ServerLevel level, BlockPos at, BlockState s) {
        if (s.getBlock() instanceof CropBlock c) return c.isMaxAge(s) ? StationTask.FARM : StationTask.NONE;
        if (s.is(BlockTags.LOGS)) return PlayerBlocks.placed(level, at) ? StationTask.NONE : StationTask.WOOD;
        if (s.is(Tags.Blocks.ORES) || s.is(BlockTags.BASE_STONE_OVERWORLD)) return PlayerBlocks.placed(level, at) ? StationTask.NONE : StationTask.MINE;
        return StationTask.NONE;
    }

    static void stroke(ServerLevel level, ServerPlayer p, StationTask t) {
        long now = level.getGameTime(), day = level.getDayTime() / 24000L;
        Stretch s = STRETCHES.computeIfAbsent(p.getUUID(), k -> new Stretch());
        if (s.trade != t || now - s.last > BREAK || now < s.last) {
            s.trade = t;
            s.strokes = 0;
        }
        if (s.day != day) { s.day = day; s.done = 0; }
        s.last = now;
        s.strokes++;
        if (s.strokes % WORD != 0) return;
        VillageFolkEntity f = beside(level, p, t);
        if (f == null) {
            s.strokes--;                                                        // looked for again at the next stroke, not counted twice
            return;
        }
        LIFTED.put(f.getUUID(), now + LASTS);
        if (LIFTED.size() > 256) LIFTED.values().removeIf(u -> now > u);
        company(level, f, p, s, day);
    }

    /** The nearest folk at that trade, at its work and awake, who doesn't think ill of them. */
    @Nullable
    private static VillageFolkEntity beside(ServerLevel level, ServerPlayer p, StationTask t) {
        VillageFolkEntity best = null;
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(NEAR, 5, NEAR))) {
            if (!f.isAlive() || f.isBaby() || f.isShowcase() || f.isSleeping() || f.ownerId() == null || f.stationTask() != t || f.offWorkNow() || f.persona().affinity(p.getUUID()) < -10) continue;
            if (best == null || f.distanceToSqr(p) < best.distanceToSqr(p)) best = f;
        }
        return best;
    }

    private static void company(ServerLevel level, VillageFolkEntity f, ServerPlayer p, Stretch s, long day) {
        RandomSource r = f.getRandom();
        String you = Belonging.first(p), real = p.getName().getString();
        String said = null;
        if ((s.done & 1) == 0) {
            s.done |= 1;
            said = word(f, r, you);
            f.persona().feelFor(p.getUUID(), real, 1);
        } else if ((s.done & 2) == 0 && s.strokes >= GOOD) {
            s.done |= 2;
            f.persona().feelFor(p.getUUID(), real, 3);
            f.persona().remember(day, real + " worked beside me " + where(s.trade), 4);
            LifeLog.note(f, day, "Worked beside " + real + " " + where(s.trade), null);
            said = FolkTalk.pick(r, "You're good at this. I mean it. I'd have said if you weren't.", "It goes quicker with two.", "I've had worse beside me. I've had worse and been paid less.", "You've done this before.", "I'll be done by three, at this rate. Don't tell anyone.", "We make a decent pair, " + you + ".");
        } else if ((s.done & 4) == 0 && s.strokes >= DINNER && f.persona().affinity(p.getUUID()) >= 5) {
            s.done |= 4;
            String gave = Callers.hand(f, p, Callers.foodOf(f));
            if (!gave.isEmpty()) {
                f.persona().feelFor(p.getUUID(), real, 1);
                said = FolkTalk.pick(r, "Here. " + FolkTalk.cap(gave) + ". You've earned it.", "Have " + gave + ". I always bring too much.", "Dinner. " + FolkTalk.cap(gave) + ". Eat it standing up, like I do.", "You'll want something in you. " + FolkTalk.cap(gave) + ".", "Halves. That's your half: " + gave + ".", "Take " + gave + ". I'd feel bad eating in front of you. I'd still do it.");
            }
        } else if ((s.done & 8) == 0 && s.strokes >= PLACE && !PlayerJobs.employed(p)) {
            s.done |= 8;
            for (PlayerJobs.Opening o : PlayerJobs.openings(f.ownerId())) {
                if (!s.trade.name().equals(o.trade())) continue;
                said = FolkTalk.pick(r, "There's a place going here, you know. " + o.wage() + " a day, with " + o.employerName() + ". Ask at the hall.", "You ought to be paid for this. " + FolkTalk.cap(o.employerName()) + " want somebody, at " + o.wage() + " a day.",
                    "They're looking for another pair of hands. " + FolkTalk.cap(o.employerName()) + ", " + o.wage() + " a day. I'd put a word in.", "If you wanted a job of it, there's one going. " + o.wage() + " a day. The board's at the hall.",
                    FolkTalk.cap(o.employerName()) + " have a notice up for this. " + o.wage() + " a day. You'd walk it.", "I'd sooner have you here than whoever they'll send. There's a place, at " + o.wage() + " a day.");
                break;
            }
        }
        if (said == null) return;
        FolkTalk.speak(f, said);
        f.getLookControl().setLookAt(p, 30.0F, 30.0F);
        if (f.ownerId() != null) Standing.stir(f.ownerId(), p.getUUID());
    }

    private static String where(StationTask t) {
        return switch (t) {
            case FARM -> "in the fields";
            case WOOD -> "in the woods";
            case MINE -> "down the mine";
            case FISH -> "at the water";
            default -> "at the work";
        };
    }

    private static String word(VillageFolkEntity f, RandomSource r, String you) {
        return switch (f.stationTask()) {
            case FARM -> FolkTalk.pick(r, "Put the seed back in after you. That's the only rule.", "A pair of hands! I'd forgotten what they looked like.", "You take that row, I'll take this one.", "Mind your back. I mean it. I didn't mind mine.", "Only the yellow ones. The green ones are next week's.", "Come to help, " + you + "? I'll not stop you.");
            case WOOD -> FolkTalk.pick(r, "Shout before it comes down.", "Take that one. I've been looking at it all morning.", "Leave me the saplings, if any drop.", "You've a good swing. Keep your feet out of it.", "Two axes. It'll sound like we know what we're doing.", "Mind the branches, " + you + ". They hold a grudge.");
            case MINE -> FolkTalk.pick(r, "Mind your head. Mind mine, too.", "Two picks. That's nearly company.", "If it's wet, stop digging.", "Never straight down. Never straight up. You knew that.", "Keep a torch behind you, " + you + ".", "You take the left. If it's shiny, I saw it first.");
            case FISH -> FolkTalk.pick(r, "Quiet. No, you're all right. The fish, I meant.", "That's my spot. There's room.", "What are you using? Don't tell me. Hope?", "They're biting for you. Typical.", "Sit down, " + you + ". It's mostly sitting.", "Nobody talks to me out here. It's perfect. Stay, though.");
            default -> "Come to help?";
        };
    }

    /** How much quicker it works for the company it has. */
    static int workPercent(VillageFolkEntity f) {
        if (LIFTED.isEmpty()) return 0;
        Long until = LIFTED.get(f.getUUID());
        return until != null && f.level().getGameTime() <= until ? LIFT : 0;
    }

    // ------------------------------------------------------------------ for the tests

    public static void strokeForTests(ServerLevel level, ServerPlayer p, StationTask t) {
        stroke(level, p, t);
    }

    public static int workPercentForTests(VillageFolkEntity f) {
        return workPercent(f);
    }
}
