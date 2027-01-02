package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [battle] The archers' volleys, laid on a place: drawn together, loosed together, a rain of arrows on a high arc over
 * whatever is between (a wall, a line of shields), and fire arrows that set roofs alight.
 *
 * <p><b>A volley.</b> On the order (WarCommand, a player's War Banner or the Captain's own judgement) an archer company
 * turns to face its mark; its sergeant calls "Draw!" and every bow comes up at once (the archers draw in unison: each
 * folk uses its bow, as a skeleton does); a second later, "Loose!", and each sends an arrow at its own spot within a few
 * blocks of the mark. Each arrow is aimed on the game's own flight (its drag and its fall worked through a tick at a
 * time), at a steep angle so it comes down over a wall onto whoever is behind it; its trail shows (a critical arrow's
 * sparks). One volley every three seconds while the order stands; each arrow out of the archer's own quiver (none left,
 * it puts up its bow: Armies.outOfArrows). Any company near the mark sees them coming and puts its shields up, and a
 * shield turned to an arrow stops it, as in the game.
 *
 * <p><b>Fire arrows.</b> With the config's fireArrows (and siegeDamage), on the order, the arrows are lit: they burn in flight (flames along their way) and where one
 * strikes something that burns (thatch, planks, wool, hay, a log) with nothing over the face it struck, it catches. The
 * town's fire brigade sees the flames as it sees any fire on its blocks (FireBrigade), rings its bell and turns out with
 * buckets. A column of smoke stands over every fire the arrows lit while it burns. Never a fire where the wars may not
 * break blocks (WarSafety: siege damage off, a player's land, a protected zone).
 *
 * <p><b>Its cost.</b> Nothing with no volley in the air; with one, each arrow a look a tick while it flies (a few dozen at
 * most) and the impact a block look.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Barrages {

    private Barrages() {}

    /** Ticks between volleys; the draw before the loose. */
    static final long EVERY = 60L, DRAW = 20L;
    /** How far off the mark an arrow's own spot is (blocks). */
    static final double SCATTER = 3.5;
    /** The arc: a high one to clear walls (degrees above the level), and the lowest it will take for a long shot. */
    static final double HIGH = 58.0, LOW = 42.0;
    /** A company this near a volley's mark sees it coming and puts its shields up, for so long. */
    static final double WARNED = 9.0;
    static final long WARNING = 70L;
    /** The arrows followed at once (their flames, where they strike), at most. */
    static final int FOLLOWED = 160;
    /** The tag on a lit arrow. */
    static final String FIRE_TAG = "mca_fire_arrow";
    /** A fire the arrows lit is watched (its smoke column) this long. */
    static final long SMOKE_FOR = 2400L;

    /** A volley in the air: where it was laid, when, by whom. */
    record Laid(double x, double z, long at, UUID town) {}

    private static final List<Laid> LAID = new ArrayList<>();
    private static final Map<UUID, Long> FLYING = new ConcurrentHashMap<>();
    private static final Map<Long, Long> FIRES = new ConcurrentHashMap<>();
    /** Tests and the books: how many arrows came down within reach of each mark, the fires lit. */
    private static final List<double[]> LANDED = new ArrayList<>();
    private static int lit;

    public static void resetForTests() {
        LAID.clear();
        FLYING.clear();
        FIRES.clear();
        LANDED.clear();
        lit = 0;
    }

    // ------------------------------------------------------------------ a company's volleys

    /** An archer company's beat with the volley order: face the mark, draw together, loose together, again every few seconds. */
    static void companyBeat(ServerLevel level, Companies.Company c, long now) {
        if (c.target == null) {
            c.order = Companies.Order.HOLD;
            return;
        }
        c.shape = Companies.Shape.ARCHER_LINE;
        List<VillageFolkEntity> archers = archers(level, c);
        if (archers.isEmpty()) {
            c.order = Companies.Order.HOLD;
            return;
        }
        if (c.drawAt < 0 && now - c.lastVolley >= EVERY - DRAW) {
            c.drawAt = now;
            for (VillageFolkEntity e : archers) {
                face(e, c.target);
                Armies.draw(e);
            }
            Companies.shoutIn(level, c, c.fireArrows ? FIRE_DRAW_LINES : DRAW_LINES);
            return;
        }
        if (c.drawAt >= 0 && now - c.drawAt >= DRAW) {
            c.drawAt = -1;
            c.lastVolley = now;
            boolean fire = c.fireArrows && WarSafety.fire();
            int shot = volley(level, archers, c.target, fire, c.town, HIGH);
            if (shot > 0) {
                c.volleys++;
                Companies.shoutIn(level, c, LOOSE_LINES);
            }
            for (VillageFolkEntity e : archers) {
                Armies.Fighter f = Armies.fighter(e.getUUID());
                if (f != null && e.countMatching(s -> s.is(Items.ARROW)) == 0) Armies.outOfArrows(e, f);
            }
        } else if (c.drawAt >= 0) {
            for (VillageFolkEntity e : archers) face(e, c.target);          // held at full draw, all of them
        }
    }

    /** The company's archers on their feet, a bow or crossbow in hand (brought to hand if in the pack). */
    static List<VillageFolkEntity> archers(ServerLevel level, Companies.Company c) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down()) continue;
            if (!(level.getEntity(m) instanceof VillageFolkEntity e)) continue;
            Armies.arm(e, f);
            if (e.getMainHandItem().getItem() instanceof ProjectileWeaponItem && e.countMatching(s -> s.is(Items.ARROW)) > 0) out.add(e);
        }
        return out;
    }

    static void face(VillageFolkEntity e, BlockPos t) {
        Armies.face(e, Armies.yawTo(t.getX() + 0.5 - e.getX(), t.getZ() + 0.5 - e.getZ()));
    }

    /**
     * One volley: every archer an arrow (out of its own quiver) at its own spot round the mark, on an arc of {@code angle}
     * degrees, lit if {@code fire}. Companies near the mark are warned. How many were loosed.
     */
    public static int volley(ServerLevel level, List<VillageFolkEntity> archers, BlockPos mark, boolean fire, UUID town, double angle) {
        int shot = 0;
        for (VillageFolkEntity e : archers) {
            double ox = (level.getRandom().nextDouble() * 2 - 1) * SCATTER, oz = (level.getRandom().nextDouble() * 2 - 1) * SCATTER;
            double tx = mark.getX() + 0.5 + ox, tz = mark.getZ() + 0.5 + oz;
            double ty = ground(level, tx, tz, mark.getY());
            if (loose(level, e, tx, ty, tz, angle, fire)) shot++;
        }
        if (shot == 0) return 0;
        synchronized (LAID) {
            LAID.add(new Laid(mark.getX() + 0.5, mark.getZ() + 0.5, level.getGameTime(), town));
            while (LAID.size() > 32) LAID.remove(0);
        }
        BlockPos at = archers.get(0).blockPosition();
        level.playSound(null, at, SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 3.0F, 0.75F);
        level.playSound(null, at, SoundEvents.CROSSBOW_SHOOT, SoundSource.NEUTRAL, 1.5F, 0.6F);
        if (fire) level.playSound(null, at, SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, 1.2F, 1.3F);
        return shot;
    }

    /** The ground (the first thing a falling arrow meets) at this column, near this height. */
    static double ground(ServerLevel level, double x, double z, int nearY) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (!Arrived.here(level, bx >> 4, bz >> 4)) return nearY;
        return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz);
    }

    /** One arrow out of the archer's quiver at that spot, on an arc of {@code angle} degrees worked out on the arrow's own flight. */
    static boolean loose(ServerLevel level, VillageFolkEntity archer, double tx, double ty, double tz, double angle, boolean fire) {
        if (!(archer.getMainHandItem().getItem() instanceof ProjectileWeaponItem)) return false;
        if (archer.isUsingItem()) archer.stopUsingItem();
        if (archer.removeMatching(s -> s.is(Items.ARROW), 1) < 1) return false;
        Arrow arrow = new Arrow(level, archer, new ItemStack(Items.ARROW), archer.getMainHandItem().copy());
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.setCritArrow(true);                                              // its trail shows the arc
        double sx = arrow.getX(), sy = arrow.getY(), sz = arrow.getZ();
        double dx = tx - sx, dz = tz - sz, h = Math.max(0.5, Math.sqrt(dx * dx + dz * dz));
        double[] aim = aim(h, ty - sy, angle);
        if (aim == null) aim = aim(h, ty - sy, LOW);
        if (aim == null) aim = new double[]{ Math.toRadians(45), 3.0 };
        double a = aim[0];
        arrow.shoot(dx / h * Math.cos(a), Math.sin(a), dz / h * Math.cos(a), (float) aim[1], 1.5F);
        if (fire) {
            arrow.igniteForSeconds(60.0F);
            arrow.addTag(FIRE_TAG);
        }
        level.addFreshEntity(arrow);
        if (FLYING.size() < FOLLOWED) FLYING.put(arrow.getUUID(), level.getGameTime());
        archer.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        Armies.face(archer, Armies.yawTo(dx, dz));
        return true;
    }

    /**
     * The speed that lands an arrow {@code dist} blocks off and {@code rise} blocks up (down if less than nought) when it
     * leaves at {@code deg} degrees: the game's flight worked through (each tick it moves, slows by a hundredth, falls
     * by a twentieth). {angle in radians, speed}, or null if no bow reaches.
     */
    @Nullable
    public static double[] aim(double dist, double rise, double deg) {
        double a = Math.toRadians(deg), lo = 0.2, hi = 3.6;
        if (reach(hi, a, rise) < dist) return null;
        for (int i = 0; i < 28; i++) {
            double mid = (lo + hi) / 2;
            if (reach(mid, a, rise) < dist) lo = mid;
            else hi = mid;
        }
        return new double[]{ a, (lo + hi) / 2 };
    }

    /** How far along the level an arrow loosed at this speed and angle has gone when it comes down to {@code rise}. */
    static double reach(double v, double a, double rise) {
        double x = 0, y = 0, vx = v * Math.cos(a), vy = v * Math.sin(a);
        for (int t = 0; t < 400; t++) {
            double nx = x + vx, ny = y + vy;
            if (vy < 0 && ny <= rise) {
                double f = (y - rise) / Math.max(1e-6, y - ny);
                return x + (nx - x) * f;
            }
            x = nx;
            y = ny;
            vx *= 0.99;
            vy = vy * 0.99 - 0.05;
        }
        return x;
    }

    /** Has a volley come down near this company lately (its shields go up)? */
    static boolean incoming(Companies.Company c, long now) {
        synchronized (LAID) {
            for (Laid l : LAID) {
                if (now - l.at > WARNING || l.town.equals(c.town)) continue;
                double dx = l.x - c.x, dz = l.z - c.z;
                if (dx * dx + dz * dz <= WARNED * WARNED) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ in the air, and where they strike

    /** Each tick, the arrows in the air: the lit ones' flames along their way; the landed forgotten. */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (FLYING.isEmpty() && FIRES.isEmpty()) return;
        long tick = event.getServer().getTickCount();
        com.jrpetty.mcassistant.Guard.run("barrages", () -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                if (!FLYING.isEmpty()) flying(level, tick);
                if (!FIRES.isEmpty() && tick % 10 == 0) smoke(level);
            }
        });
    }

    static void flying(ServerLevel level, long tick) {
        for (Iterator<Map.Entry<UUID, Long>> it = FLYING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Long> e = it.next();
            Entity en = level.getEntity(e.getKey());
            if (en == null) {
                if (level.getGameTime() - e.getValue() > 400) it.remove();
                continue;
            }
            if (!(en instanceof AbstractArrow a) || level.getGameTime() - e.getValue() > 400) {
                it.remove();
                continue;
            }
            if (a.getDeltaMovement().lengthSqr() < 0.01 || a.onGround()) {
                record(a);
                it.remove();
                continue;
            }
            if (a.getTags().contains(FIRE_TAG) && (tick + a.getId()) % 2 == 0) {
                level.sendParticles(ParticleTypes.FLAME, a.getX(), a.getY(), a.getZ(), 1, 0.02, 0.02, 0.02, 0.005);
                if ((tick + a.getId()) % 6 == 0) level.sendParticles(ParticleTypes.SMOKE, a.getX(), a.getY(), a.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    static void record(Entity a) {
        synchronized (LANDED) {
            LANDED.add(new double[]{ a.getX(), a.getY(), a.getZ() });
            while (LANDED.size() > 400) LANDED.remove(0);
        }
    }

    /** A lit arrow strikes something that burns: it catches, if the wars may burn it. */
    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent ev) {
        if (!(ev.getProjectile() instanceof AbstractArrow a) || !(a.level() instanceof ServerLevel level)) return;
        if (FLYING.containsKey(a.getUUID())) {
            record(a);
            FLYING.remove(a.getUUID());
        }
        if (!a.getTags().contains(FIRE_TAG) || ev.getRayTraceResult().getType() != HitResult.Type.BLOCK) return;
        BlockHitResult hit = (BlockHitResult) ev.getRayTraceResult();
        com.jrpetty.mcassistant.Guard.run("fire arrow", () -> kindle(level, hit.getBlockPos(), hit.getDirection()));
        a.removeTag(FIRE_TAG);
    }

    /** Fire on the face of this block, if it burns and the wars may burn it. Whether it caught. */
    public static boolean kindle(ServerLevel level, BlockPos pos, Direction face) {
        BlockState st = level.getBlockState(pos);
        BlockPos firePos = pos.relative(face);
        if (!level.getBlockState(firePos).isAir() || !st.isFlammable(level, pos, face)) {
            // An arrow in a roof's side: the place above, if the roof burns there.
            firePos = pos.above();
            if (!level.getBlockState(firePos).isAir() || !st.isFlammable(level, pos, Direction.UP)) return false;
        }
        Villages.Village v = Villages.nearest(level, pos, Villages.VILLAGE_RANGE);
        if (!WarSafety.mayBurn(level, v == null ? null : v.id(), pos)) return false;
        level.setBlock(firePos, BaseFireBlock.getState(level, firePos), 11);
        level.playSound(null, firePos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
        FIRES.put(firePos.asLong(), level.getGameTime());
        lit++;
        if (v != null) {
            WarCommand.note(v.id(), "fire", "fire arrows set " + Villages.name(v.id()) + " alight");
            FeatHints.hint(level, v.id(), firePos, "battle_fire", "Fire arrows! The fire brigade turns out with buckets; the town's books tell what burned.");
        }
        return true;
    }

    /** The smoke columns over the fires the arrows lit, while they burn. */
    static void smoke(ServerLevel level) {
        long now = level.getGameTime();
        for (Iterator<Map.Entry<Long, Long>> it = FIRES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, Long> e = it.next();
            BlockPos p = BlockPos.of(e.getKey());
            if (now - e.getValue() > SMOKE_FOR || !Arrived.at(level, p)) {
                it.remove();
                continue;
            }
            boolean burning = false;
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, -1, -2), p.offset(2, 2, 2))) {
                if (level.getBlockState(q).getBlock() instanceof BaseFireBlock) { burning = true; break; }
            }
            if (!burning) {
                if (now - e.getValue() > 200) it.remove();
                continue;
            }
            level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 2, 0.4, 0.2, 0.4, 0.01);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, p.getX() + 0.5, p.getY() + 0.8, p.getZ() + 0.5, 3, 0.5, 0.3, 0.5, 0.02);
        }
    }

    // ------------------------------------------------------------------ voices

    static final String[] DRAW_LINES = { "Draw!", "Nock! Draw!", "Bows up!", "Draw — and hold.", "Mark your spot. Draw!", "Up! Up! Draw!" };
    static final String[] FIRE_DRAW_LINES = { "Light them! Draw!", "Fire arrows — draw!", "Dip and draw!", "Flames up, bows up!",
        "Light, nock, draw!", "Give their roofs something to think about. Draw!" };
    static final String[] LOOSE_LINES = { "Loose!", "Now! Loose!", "Let them fly!", "Loose — and again!", "Over the wall — loose!", "Rain on them!" };

    // ------------------------------------------------------------------ tests and the books

    /** How many arrows came down within {@code r} of this spot since the last reset. */
    public static int landedNear(double x, double z, double r) {
        int n = 0;
        synchronized (LANDED) {
            for (double[] p : LANDED) {
                double dx = p[0] - x, dz = p[2] - z;
                if (dx * dx + dz * dz <= r * r) n++;
            }
        }
        return n;
    }

    /** Tests: the last arrow to come down, x y z (none: empty). */
    public static String lastLandedForTests() {
        synchronized (LANDED) {
            if (LANDED.isEmpty()) return "none";
            double[] p = LANDED.get(LANDED.size() - 1);
            return String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", p[0], p[1], p[2]);
        }
    }

    /** How many arrows have come down, anywhere. */
    public static int landed() {
        synchronized (LANDED) {
            return LANDED.size();
        }
    }

    /** How many fires the arrows lit. */
    public static int lit() {
        return lit;
    }

    /** Tests: the arrows in the air now. */
    public static int flyingForTests() {
        return FLYING.size();
    }
}
