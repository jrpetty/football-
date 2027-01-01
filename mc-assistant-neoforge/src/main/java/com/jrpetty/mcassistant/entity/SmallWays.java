package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.SmallWayBook;
import com.jrpetty.mcassistant.village.SmallWayBook.Cue;
import com.jrpetty.mcassistant.village.SmallWayBook.Way;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [alike107] The little ways folk have (SmallWayBook), done where a player can see them: it bows to a cat going by, shuts the door twice,
 * tells the cow its troubles, waves the sun down. Each has two, from what the fewest in its town have. Now and then only, a few minutes
 * between, never in the middle of a talk, a fight or an alarm, never two at once about one player; and nothing is done with nobody by.
 */
public final class SmallWays {

    private SmallWays() {}

    /** When each may next do one of its own, and when each player last saw one. */
    private static final Map<UUID, Long> NEXT = new ConcurrentHashMap<>(), SEEN = new ConcurrentHashMap<>();
    /** Tests: which way each did last. */
    private static final Map<UUID, Integer> DID = new ConcurrentHashMap<>();

    static final double NEAR = 14.0;

    public static void resetForTests() {
        NEXT.clear();
        SEEN.clear();
        DID.clear();
    }

    /** Every three seconds (Individual.tick). */
    static void tick(VillageFolkEntity f, ServerLevel level) {
        if (!OwnWays.live() || f.isBaby() || f.isSleeping() || f.ownerId() == null || f.isHired() || !f.persona().rolled()) return;
        long now = level.getGameTime();
        Long next = NEXT.get(f.getUUID());
        if (next == null) {
            NEXT.put(f.getUUID(), now + 200 + f.getRandom().nextInt(2400));      // not the whole street at once, the moment they are met
            return;
        }
        if (now < next && next - now < 20_000) return;
        Player p = level.getNearestPlayer(f, NEAR);
        if (p == null || p.isSpectator() && !p.isCreative()) return;
        Long seen = SEEN.get(p.getUUID());
        if (seen != null && now - seen < 500 && now >= seen) return;
        if (f.talkPartner() != null || f.getTarget() != null || f.hurtTime > 0 || Raids.underAlarm(f.ownerId()) || f.persona().mood() < 15) return;
        RandomSource r = f.getRandom();
        int own = SmallWayBook.byWords(f.persona().quirk()), other = OwnWays.of(f)[OwnWays.SMALL];
        int first = own >= 0 && r.nextBoolean() ? own : other, second = first == own ? other : own;
        if (perform(f, level, first, p) || second >= 0 && perform(f, level, second, p)) {
            NEXT.put(f.getUUID(), now + 3600 + r.nextInt(3600));
            SEEN.put(p.getUUID(), now);
        } else {
            NEXT.put(f.getUUID(), now + 240 + r.nextInt(200));                   // nothing to bring it on just now: looked for again in a while
        }
    }

    /** One way done, if what brings it on is there. */
    static boolean perform(VillageFolkEntity f, ServerLevel level, int which, Player p) {
        if (which < 0 || which >= SmallWayBook.all().size()) return false;
        Way w = SmallWayBook.all().get(which);
        Object[] at = cue(f, level, w.cue(), p);
        if (at == null) return false;
        Vec3 look = (Vec3) at[0];
        String who = (String) at[1];
        RandomSource r = f.getRandom();
        if (look != null) f.getLookControl().setLookAt(look.x, look.y, look.z, 30.0F, 40.0F);
        Manner.idle(f, gesture(w.gesture()), 50 + r.nextInt(20));
        sign(f, level, w.sign());
        DID.put(f.getUUID(), which);
        if (r.nextInt(10) < (f.life().has(Social.Trait.SHY) ? 5 : 8)) {
            String hour = hour(level.getDayTime() % 24000L);
            FolkTalk.speak(f, FolkTalk.pick(r, w.lines()).replace("{who}", who).replace("{Who}", who).replace("{hour}", hour)
                .replace("{Hour}", Character.toUpperCase(hour.charAt(0)) + hour.substring(1)));
        }
        return true;
    }

    /** What brings it on: where it looks (null: nowhere in particular) and whose name it says; null if it isn't there. */
    @Nullable
    private static Object[] cue(VillageFolkEntity f, ServerLevel level, Cue cue, Player p) {
        long tod = level.getDayTime() % 24000L;
        BlockPos at = f.blockPosition();
        Vec3 up = f.getEyePosition().add(f.getLookAngle().multiply(3, 0, 3)).add(0, 6, 0);
        return switch (cue) {
            case WORK -> f.onShift() && !f.offWorkNow() && f.stationTask() != AssistantEntity.StationTask.NONE ? there(null) : null;
            case IDLE -> !f.onShift() || f.offWorkNow() ? there(null) : null;
            case DAWN -> (tod < 1800 || tod > 23300) && level.canSeeSky(at.above(2)) ? there(new Vec3(f.getX() + 40, f.getEyeY() + 6, f.getZ())) : null;
            case DUSK -> tod > 11000 && tod < 13600 ? there(new Vec3(f.getX() - 40, f.getEyeY() + 6, f.getZ())) : null;
            case NIGHT -> tod > 13200 && tod < 22800 && !level.isRaining() && level.canSeeSky(at.above(2)) ? there(up) : null;
            case RAIN -> Arrived.rainsAt(level, at.above(2)) ? there(up) : null;
            case SKY -> tod < 12500 && level.canSeeSky(at.above(2)) ? there(up) : null;
            case COLD -> tod > 12500 || level.isRaining() || Arrived.biome(level, at).value().coldEnoughToSnow(at) ? there(null) : null;
            case PLAYER -> p.distanceToSqr(f) < 64.0 ? there(p.getEyePosition()) : null;
            case FOLK, GUARD -> {
                VillageFolkEntity best = null;
                for (VillageFolkEntity g : level.getEntitiesOfClass(VillageFolkEntity.class, f.getBoundingBox().inflate(7, 3, 7), g -> g != f && !g.isSleeping() && g.talkPartner() == null)) {
                    if (cue == Cue.GUARD && g.stationTask() != AssistantEntity.StationTask.GUARD) continue;
                    if (best == null || g.distanceToSqr(f) < best.distanceToSqr(f)) best = g;
                }
                yield best == null ? null : new Object[]{ best.getEyePosition(), best.displayNameCap() };
            }
            case CHICKEN -> beast(f, level, Chicken.class);
            case COW -> beast(f, level, Cow.class);
            case CAT -> beast(f, level, Cat.class);
            case DOG -> beast(f, level, Wolf.class);
            case BEE -> beast(f, level, Bee.class);
            case FLOWER -> block(level, at, 4, 1, s -> s.is(BlockTags.SMALL_FLOWERS) || s.is(BlockTags.TALL_FLOWERS));
            case WATER -> block(level, at, 5, 2, s -> s.getFluidState().is(FluidTags.WATER));
            case DOOR -> block(level, at, 3, 1, s -> s.getBlock() instanceof DoorBlock);
            case BELL -> block(level, at, 8, 4, s -> s.getBlock() instanceof BellBlock);
            case TREE -> block(level, at, 4, 1, s -> s.is(BlockTags.LOGS));
            case FIRE -> block(level, at, 5, 2, s -> s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT)
                && (s.is(BlockTags.CAMPFIRES) || s.is(Blocks.FURNACE) || s.is(Blocks.BLAST_FURNACE) || s.is(Blocks.SMOKER)) || s.is(BlockTags.FIRE));
        };
    }

    private static Object[] there(@Nullable Vec3 look) {
        return new Object[]{ look, "" };
    }

    @Nullable
    private static <T extends LivingEntity> Object[] beast(VillageFolkEntity f, ServerLevel level, Class<T> kind) {
        T best = null;
        for (T e : level.getEntitiesOfClass(kind, f.getBoundingBox().inflate(7, 3, 7), LivingEntity::isAlive)) if (best == null || e.distanceToSqr(f) < best.distanceToSqr(f)) best = e;
        return best == null ? null : there(best.getEyePosition());
    }

    @Nullable
    private static Object[] block(ServerLevel level, BlockPos at, int wide, int high, java.util.function.Predicate<BlockState> is) {
        BlockPos best = null;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-wide, -high, -wide), at.offset(wide, high, wide))) {
            if (best != null && q.distSqr(at) >= best.distSqr(at) || !is.test(level.getBlockState(q))) continue;
            best = q.immutable();
        }
        return best == null ? null : there(Vec3.atCenterOf(best));
    }

    private static int gesture(String name) {
        return switch (name) {
            case "STRETCH" -> Manner.STRETCH;
            case "YAWN" -> Manner.YAWN;
            case "SCRATCH" -> Manner.SCRATCH;
            case "CROSSED" -> Manner.CROSSED;
            case "WAVE" -> Manner.WAVE;
            case "LAUGH" -> Manner.LAUGH;
            case "READ" -> Manner.READ;
            default -> Manner.TAP;
        };
    }

    private static void sign(VillageFolkEntity f, ServerLevel level, String what) {
        double x = f.getX(), y = f.getY() + f.getBbHeight() + 0.35, z = f.getZ();
        ParticleOptions p = switch (what) {
            case "note" -> ParticleTypes.NOTE;
            case "happy" -> ParticleTypes.HAPPY_VILLAGER;
            case "sun" -> ParticleTypes.WAX_ON;
            case "heart" -> ParticleTypes.HEART;
            case "angry" -> ParticleTypes.ANGRY_VILLAGER;
            case "worry" -> ParticleTypes.FALLING_WATER;
            case "stone" -> new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLESTONE.defaultBlockState());
            case "splash" -> ParticleTypes.SPLASH;
            default -> null;
        };
        if (p == null) return;
        if (what.equals("splash")) {                                             // both feet in it
            f.getJumpControl().jump();
            level.sendParticles(p, x, f.getY() + 0.1, z, 30, 0.45, 0.05, 0.45, 0.1);
            f.playSound(SoundEvents.PLAYER_SPLASH, 0.35F, 1.2F + f.getRandom().nextFloat() * 0.3F);
            return;
        }
        level.sendParticles(p, x, y, z, what.equals("note") ? 2 : what.equals("heart") || what.equals("angry") ? 1 : 5, 0.25, 0.12, 0.25, what.equals("note") ? 0.6 : 0.0);
    }

    /** The hour as somebody would say it: "ten in the morning". */
    static String hour(long tod) {
        int h = (int) ((tod / 1000L + 6) % 24), half = tod % 1000L >= 500 ? 1 : 0;
        if (h == 12 && half == 0) return "noon";
        if (h == 0 && half == 0) return "midnight";
        String[] n = { "twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven" };
        String part = h < 12 ? "in the morning" : h < 18 ? "in the afternoon" : h < 22 ? "in the evening" : "at night";
        return (half == 1 ? "half past " : "") + n[h % 12] + " " + part;
    }

    /** Tests: the way it did last, as others say it, or "". */
    public static String didForTests(VillageFolkEntity f) {
        Integer i = DID.get(f.getUUID());
        return i == null ? "" : SmallWayBook.all().get(i).seen().toLowerCase(Locale.ROOT);
    }

    /** Tests: this one done now, if what brings it on is there. */
    public static boolean doForTests(VillageFolkEntity f, String seen, Player p) {
        return f.level() instanceof ServerLevel level && perform(f, level, SmallWayBook.byWords(seen), p);
    }

    /** Tests: it may do one from its next look on. */
    public static void readyForTests(VillageFolkEntity f) {
        NEXT.put(f.getUUID(), 0L);
    }
}
