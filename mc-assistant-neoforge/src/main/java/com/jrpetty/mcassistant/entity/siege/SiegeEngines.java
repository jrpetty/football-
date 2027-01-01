package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Wars;
import com.jrpetty.mcassistant.net.SiegeNetwork;
import com.jrpetty.mcassistant.village.Ballistics;
import com.jrpetty.mcassistant.village.InventionTree.Invention;
import com.jrpetty.mcassistant.village.SiegeSpec;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * [siege] The siege engines at work: put up, wound, loaded, aimed and let go; a ram pushed to a gate and swung till it
 * breaks; their crews of folk and players; who may strike where; and the aim screen's side of it on the server. The calls
 * war-battle makes go through {@link SiegeApi}, which hands them here.
 *
 * <h2>Hands</h2>
 * An engine's hands are its folk crew at their posts (SiegeCrews walks them there; never a jump) and the players working
 * it (each player who winds, loads or fires counts for a while, as long as it stays near): any mix. The more hands up to
 * what it wants, and the more practised they are (each shot a crew member has fired at it is drill), the quicker it is
 * wound and the truer it throws (Ballistics.reload, Ballistics.spread). A hand short is slower; none, and it waits.
 *
 * <h2>Where a shot may break things</h2>
 * Never with the server's switch off; never near the world's spawn; a town's ground only by a side at war with it (an
 * engine of a town at war with it, or a player of such a town); the wild by a side at war, or by any player if the server
 * allows players engines outside a war. A shot refused still flies and lands, and strikes bodies; it only breaks nothing,
 * and the aim screen says so before it is let go (its target ring red, the reason under it).
 */
public final class SiegeEngines {

    private SiegeEngines() {}

    /** The engines alive, by id (each says it is here every tick). */
    static final Map<UUID, SiegeEngineEntity> LIVE = new ConcurrentHashMap<>();
    /** Who has the aim screen open on which engine. */
    static final Map<UUID, UUID> VIEWING = new ConcurrentHashMap<>();
    /** Whoever listens for impacts and gates broken (war-battle's books, the tests). */
    static final List<Consumer<SiegeImpact.Impact>> IMPACT_HEARD = new CopyOnWriteArrayList<>();
    static final List<Consumer<SiegeEngineEntity>> GATE_HEARD = new CopyOnWriteArrayList<>();
    /** The last impacts (for the tests and the screen). */
    static final List<SiegeImpact.Impact> LAST = new CopyOnWriteArrayList<>();
    /** A player's hand counts this long after it last wound, loaded or fired, while it stays this near. */
    static final int PLAYER_HAND = 160;
    static final double PLAYER_NEAR = 8.0;
    /** Ticks a crew takes to put an engine up, with one hand (more hands quicker). */
    static final int ASSEMBLE = 160;
    /** A ram's blow every so often, at a gate. */
    static final int BLOW_EVERY = 40;
    /** [siege408] The work in putting a town's engine together off its wagon, or taking it apart again (ticks of one hand). */
    static final float UNPACK = 480.0F;
    /** [siege408] A ram that comes no nearer its gate in this long is stuck. */
    static final int RAM_STUCK = 900;
    /** The last refusal of deploy, and why. */
    static String why = "";

    public static void resetForTests() {
        LIVE.clear();
        BESETTING.clear();
        VIEWING.clear();
        IMPACT_HEARD.clear();
        GATE_HEARD.clear();
        LAST.clear();
        WallSections.HEARD.clear();
        WallSections.LAST.clear();
        WallSections.LAST_HIT.clear();
        WallMasons.resetForTests();
        SiegeCrews.resetForTests();
        why = "";
    }

    // ------------------------------------------------------------------ put up, taken down

    /** Put an engine up here (no cost: the caller has paid). Built at once; {@link SiegeEngineEntity.State#BUILDING} to assemble. */
    public static SiegeEngineEntity place(ServerLevel level, Engine kind, Vec3 at, float yaw, @Nullable UUID town, @Nullable UUID player) {
        SiegeEngineEntity e = new SiegeEngineEntity(SiegeRegistry.ENGINE.get(), level);
        e.setKind(kind);
        e.moveTo(at.x, at.y, at.z, yaw, 0);
        e.setAimYaw(yaw);
        e.setYRot(yaw);
        e.town = town;
        e.player = player;
        e.status = kind.title + " put up.";
        level.addFreshEntity(e);
        LIVE.put(e.getUUID(), e);
        return e;
    }

    /** [siegecraft] A player's engine set down off its item: the parts thrown down with a clatter, a crate's worth of dust. */
    static void putDown(ServerLevel level, SiegeEngineEntity e) {
        level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.2F, 0.6F);
        level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8F, 0.7F);
        SiegeImpact.near(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState()),
            e.getX(), e.getY() + 0.1, e.getZ(), 16, e.getBbWidth() * 0.4, 0.05, e.getBbWidth() * 0.4, 0.1);
        SiegeImpact.near(level, ParticleTypes.POOF, e.getX(), e.getY() + 0.2, e.getZ(), 6, e.getBbWidth() * 0.4, 0.05, e.getBbWidth() * 0.4, 0.02);
    }

    /** Why an engine can't go up here (null: it can). */
    @Nullable
    static String mayPutUp(ServerLevel level, Engine kind, BlockPos at, ServerPlayer p) {
        AABB box = kind == Engine.TREBUCHET ? new AABB(at).inflate(1.5, 0, 1.5).expandTowards(0, 6, 0) : new AABB(at).inflate(0.6, 0, 0.6).expandTowards(0, 1, 0);
        if (!level.noCollision(box)) return "it wants clear ground" + (kind == Engine.TREBUCHET ? " four across and eight high" : "");
        return null;
    }

    /**
     * [siege408] Can this engine stand here: ground level to a step under all of it, dry, and open (Heightmap: no roof, no trunk)?
     * With a mark, from here its shot must come down on it too: laid and thrown on paper (SiegeAim), landing within a few blocks.
     */
    static boolean standable(ServerLevel level, Engine kind, BlockPos at, @Nullable Vec3 mark) {
        int r = kind == Engine.TREBUCHET ? 2 : 1, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int x = at.getX() + dx, z = at.getZ() + dz;
            if (!com.jrpetty.mcassistant.entity.Arrived.here(level, x >> 4, z >> 4)) return false;
            int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (!level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) return false;
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        if (hi - lo > 1 || Math.abs(at.getY() - hi) > 1 || mayPutUp(level, kind, at.atY(hi), null) != null) return false;
        if (mark == null || !kind.throwsShot()) return true;
        SiegeEngineEntity e = new SiegeEngineEntity(SiegeRegistry.ENGINE.get(), level);       // never set in the world: only to lay it on paper
        e.setKind(kind);
        float yaw = (float) (Mth.atan2(-(mark.x - at.getX() - 0.5), mark.z - at.getZ() - 0.5) * Mth.RAD_TO_DEG);
        e.moveTo(at.getX() + 0.5, hi, at.getZ() + 0.5, yaw, 0);
        e.setAimYaw(yaw);
        if (!aimAt(level, e, mark)) return false;
        SiegeAim.Arc arc = SiegeAim.predict(level, e, null);
        return arc.landing() != null && arc.landing().distanceToSqr(mark) < 9 * 9;
    }

    /**
     * [war-battle] A town brings an engine to the field: the engine out of its armoury (or stores), assembled where it is
     * set down by its crew over a few seconds, and shot carried up from the stores to its pile. Null (and {@link #why}) if
     * the town does not know how to build it, has none, or has all the engines the battle allows.
     */
    @Nullable
    public static SiegeEngineEntity deploy(ServerLevel level, UUID town, Engine kind, BlockPos at, float yaw, @Nullable String battle) {
        Invention needs = kind == Engine.CANNON ? Invention.BLACK_POWDER : Invention.SIEGE_ENGINES;
        if (!SiegeTown.knows(town, needs) && !(kind == Engine.RAM)) {
            why = SiegeTown.name(town) + " does not know " + (needs == Invention.BLACK_POWDER ? "Black Powder" : "Siege Engines") + " yet";
            return null;
        }
        int have = 0;
        for (SiegeEngineEntity e : LIVE.values()) {
            if (!e.isRemoved() && town.equals(e.town) && (battle == null || battle.equals(e.battle))) have++;
        }
        if (have >= SiegeConfig.maxEngines()) {
            why = "the battle already has " + have + " of " + SiegeTown.name(town) + "'s engines (the most allowed)";
            return null;
        }
        ItemStack parts = SiegeTown.takeOne(level, town, s -> s.is(SiegeRegistry.engineItem(kind)));
        if (parts.isEmpty()) {
            why = SiegeTown.name(town) + " has no " + kind.title.toLowerCase(Locale.ROOT) + " in its armoury or stores";
            return null;
        }
        why = "";
        SiegeEngineEntity e = unpack(level, kind, SiegeEngineEntity.soundness(kind, parts), at, yaw, town, null);   // its first shot out of the stores, as it is
        e.battle = battle;
        return e;
    }

    /**
     * [siege408] A town's engine unpacked: its parts laid out here for its crew to put together (nobody at it, and it lies
     * there in pieces), as sound as it was when it was packed, and shot brought to its pile. The caller has taken the
     * engine out of wherever it was.
     */
    static SiegeEngineEntity unpack(ServerLevel level, Engine kind, float health, BlockPos at, float yaw, UUID town, @Nullable String battle) {
        SiegeEngineEntity e = place(level, kind, Vec3.atBottomCenterOf(at), yaw, town, null);
        e.battle = battle;
        e.setHealth(Math.min(kind.health, Math.max(1, health)));
        e.setBuild(0.0F);
        e.setState(SiegeEngineEntity.State.BUILDING);
        if (kind.throwsShot()) supply(level, e, 12);
        e.status = "Unpacked by " + SiegeTown.name(town) + "; the crew is putting it together.";
        return e;
    }

    /** [siege408] Everything it packs down to: the engine in its parts, and what is with it (its pile, the shot in it, its powder). Nothing is left behind. */
    static List<ItemStack> pack(SiegeEngineEntity e) {
        List<ItemStack> out = new ArrayList<>();
        out.add(e.asItem());
        int[] shot = e.pile.clone();
        if (e.loaded() != null) shot[e.loaded().ordinal()]++;
        if (e.loadingShot != null) shot[e.loadingShot.ordinal()]++;
        for (Ammo a : Ammo.values()) if (shot[a.ordinal()] > 0) stacks(out, SiegeRegistry.ammoItem(a), shot[a.ordinal()]);
        int powder = e.powder + (e.kind() == Engine.CANNON && e.state() != SiegeEngineEntity.State.FIRING ? e.charged : 0);
        if (powder > 0) stacks(out, Items.GUNPOWDER, powder);
        return out;
    }

    private static void stacks(List<ItemStack> out, net.minecraft.world.item.Item it, int n) {
        while (n > 0) {
            int k = Math.min(n, it.getDefaultMaxStackSize());
            out.add(new ItemStack(it, k));
            n -= k;
        }
    }

    /** [siege408] Emptied (all it held packed), so nothing of it is given twice. */
    static void emptied(SiegeEngineEntity e) {
        java.util.Arrays.fill(e.pile, 0);
        e.setLoaded(null);
        e.loadingShot = null;
        e.powder = 0;
        e.charged = 0;
        e.syncPile();
    }

    /** [siege408] Powder brought for each ball: a middling charge and a pinch for the touch-hole. */
    static final int POWDER_A_BALL = 3;

    /** Shot (and a cannon's powder) carried up to its pile: out of its army's wagons on campaign, else the town's stores; up to {@code most}. How many came. */
    public static int supply(ServerLevel level, SiegeEngineEntity e, int most) {
        if (e.town == null) return 0;
        int got = 0;
        for (Ammo a : Ammo.values()) {
            if (!e.kind().takes(a)) continue;
            while (got < most && pileTotal(e) < SiegeEngineEntity.PILE_MOST && SiegeTown.shot(level, e.town, e.battle, SiegeRegistry.ammoItem(a))) {
                e.pile[a.ordinal()]++;
                got++;
            }
        }
        if (e.kind() == Engine.CANNON) {
            // [siege408] Powder by the balls it has to throw, whether or not any came just now: a full pile and an empty keg fires nothing.
            int want = Math.min(SiegeEngineEntity.POWDER_MOST, (pileTotal(e) + (e.loaded() != null ? 1 : 0)) * POWDER_A_BALL);
            while (e.powder < want && SiegeTown.shot(level, e.town, e.battle, Items.GUNPOWDER)) e.powder++;
        }
        e.syncPile();
        return got;
    }

    static int pileTotal(SiegeEngineEntity e) {
        int n = 0;
        for (int v : e.pile) n += v;
        return n;
    }

    /** May this player take the engine down (sneak and strike it)? Its maker, a citizen of its town, or an operator. */
    static boolean mayTakeDown(ServerPlayer p, SiegeEngineEntity e) {
        if (p.hasPermissions(2)) return true;
        if (e.player != null && e.player.equals(p.getUUID())) return true;
        // [siege408] One out with the army is the army's, till it is home again: no citizen walks off with it from under its crew.
        return e.town != null && e.battle == null && !e.stray && e.town.equals(SiegeTown.townOf(p.getUUID()));
    }

    /** [siege408] May this player lend its crew a hand? Whoever may take it down, and anybody of its side. */
    static boolean mayHelp(ServerPlayer p, SiegeEngineEntity e) {
        return mayTakeDown(p, e) || e.town != null && e.town.equals(SiegeTown.townOf(p.getUUID())) || SiegeTown.fightsFor(p, e.town);
    }

    /** Taken down by a player: the engine back as an item, its pile with it. */
    static void takeDown(ServerLevel level, SiegeEngineEntity e, ServerPlayer p) {
        List<ItemStack> back = pack(e);
        emptied(e);
        if (e.isLeashed()) {
            e.dropLeash(true, false);
            back.add(new ItemStack(Items.LEAD));
        }
        for (ItemStack s : back) if (!p.getInventory().add(s)) p.drop(s, false);
        level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0F, 0.8F);
        gone(e);
        e.discard();
    }

    /** Broken apart (its hit points gone): planks and iron scattered, its crew stood down. */
    static void wrecked(ServerLevel level, SiegeEngineEntity e, DamageSource source) {
        e.setState(SiegeEngineEntity.State.BROKEN);
        SiegeImpact.burst(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DARK_OAK_PLANKS.defaultBlockState()),
            e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 120, e.getBbWidth() * 0.4, e.getBbHeight() * 0.4, e.getBbWidth() * 0.4, 0.3);
        SiegeImpact.burst(level, ParticleTypes.LARGE_SMOKE, e.getX(), e.getY() + 1, e.getZ(), 30, 1, 1, 1, 0.05);
        level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 3.0F, 0.5F);
        level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 3.0F, 0.6F);
        boolean burnt = source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE);
        for (ItemStack s : wreckage(e.kind(), burnt, level.random)) e.spawnAtLocation(s);
        // [siege408] Its shot lies where it was piled; its powder and its fire pots go up if it burnt.
        for (ItemStack s : pack(e)) {
            if (s.is(SiegeRegistry.engineItem(e.kind())) || burnt && (s.is(Items.GUNPOWDER) || s.is(SiegeRegistry.ammoItem(Ammo.FIRE_POT)))) continue;
            e.spawnAtLocation(s);
        }
        emptied(e);
        if (e.isLeashed()) e.dropLeash(true, true);
        if (e.town != null) SiegeTown.tell(level, e.town, "our " + e.kind().title.toLowerCase(Locale.ROOT) + " was broken in the field");
        String who = source.getEntity() == null ? "" : " by " + source.getEntity().getName().getString();
        e.status = "Broken" + who + ".";
        if (e.battle != null) com.mojang.logging.LogUtils.getLogger().info("[MCA-WAR] {}'s {} was broken at {}{} ({})", e.town == null ? "a player" : com.jrpetty.mcassistant.entity.Villages.name(e.town),
            e.kind().id(), e.blockPosition().toShortString(), who, source.getMsgId());
        gone(e);
        e.discard();
    }

    /**
     * What is left of a broken engine (SiegeSpec.salvage): a part or two that came through whole, and of the smashed rest
     * some planks, nuggets and cord, never more than its parts were made of; burnt timber leaves half again and a little
     * charcoal.
     */
    static List<ItemStack> wreckage(Engine k, boolean burnt, net.minecraft.util.RandomSource r) {
        SiegeSpec.Salvage s = SiegeSpec.salvage(k, burnt, n -> n <= 1 ? 0 : r.nextInt(n));
        List<ItemStack> out = new ArrayList<>();
        s.parts().forEach((p, n) -> out.add(new ItemStack(SiegeRegistry.partItem(p), n)));
        if (s.planks() > 0) out.add(new ItemStack(Items.DARK_OAK_PLANKS, s.planks()));
        if (s.charcoal() > 0) out.add(new ItemStack(Items.CHARCOAL, s.charcoal()));
        if (s.nuggets() > 0) out.add(new ItemStack(Items.IRON_NUGGET, s.nuggets()));
        if (s.string() > 0) out.add(new ItemStack(Items.STRING, s.string()));
        return out;
    }

    /** The side it is on: its town's, or its maker's town. */
    @Nullable
    static UUID side(SiegeEngineEntity e) {
        return e.town != null ? e.town : e.player != null ? SiegeTown.townOf(e.player) : null;
    }

    /** Who struck it lately and is near it still, to be driven off by its crew: never one of its own side. */
    @Nullable
    static net.minecraft.world.entity.LivingEntity foe(ServerLevel level, SiegeEngineEntity e) {
        if (e.struckBy == null || level.getGameTime() - e.struckAt > 100) return null;
        if (!(level.getEntity(e.struckBy) instanceof net.minecraft.world.entity.LivingEntity l) || !l.isAlive() || l.distanceTo(e) > 12) return null;
        if (l instanceof ServerPlayer p && (mayTakeDown(p, e) || p.isCreative() || p.isSpectator())) return null;
        UUID side = side(e);
        if (l instanceof VillageFolkEntity f && (side == null || side.equals(f.ownerId()) || SiegeCrews.isCrew(f.getUUID()))) return null;
        return l;
    }

    /** [siege459] The soldiers at an enemy's engine, or coming on at it, and until when its own day waits (a second and a half at a time). */
    private static final Map<UUID, Long> BESETTING = new java.util.concurrent.ConcurrentHashMap<>();

    /** [siege459] Is this folk at an enemy's engine just now? (It struck it once and walked off home to its dinner.) */
    public static boolean besetting(VillageFolkEntity f) {
        if (BESETTING.isEmpty()) return false;
        Long until = BESETTING.get(f.getUUID());
        if (until == null) return false;
        if (until >= f.level().getGameTime() && until - f.level().getGameTime() <= 30L) return true;
        BESETTING.remove(f.getUUID());
        return false;
    }

    /**
     * An enemy's men about it, every second: soldiers (an army's, or anybody of a town at war with its side with a blade in
     * hand) who come up to it hack at it with what they hold, those near come on at it when they have nobody else to fight,
     * and bowmen near enough loose at it.
     */
    static void beset(ServerLevel level, SiegeEngineEntity e) {
        UUID side = side(e);
        if (side == null) return;
        AABB box = e.getBoundingBox();
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, box.inflate(24),
                x -> !SiegeCrews.isCrew(x.getUUID()) && SiegeTown.enemyInArms(x, side))) {
            double reach = Math.sqrt(box.distanceToSqr(f.position()));
            if (reach < 12 && !f.hasLineOfSight(e)) continue;               // [siege408] not through the shut gate, nor through the wall
            if (f.getMainHandItem().getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem) {
                if (reach > 4 && f.getTarget() == null && f.hasLineOfSight(e) && level.random.nextInt(3) == 0) {
                    SiegeTown.loose(level, f, new Vec3(e.getX(), e.getY() + e.getBbHeight() * 0.4, e.getZ()));
                }
                continue;
            }
            if (reach < 12 && f.getTarget() == null) BESETTING.put(f.getUUID(), level.getGameTime() + 30L);
            if (reach <= 2.2) {
                f.getNavigation().stop();
                float face = (float) (Mth.atan2(-(e.getX() - f.getX()), e.getZ() - f.getZ()) * Mth.RAD_TO_DEG);
                f.setYRot(face);
                f.setYHeadRot(face);
                f.swing(InteractionHand.MAIN_HAND);
                net.minecraft.world.entity.ai.attributes.AttributeInstance a = f.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
                e.hurt(f.damageSources().mobAttack(f), a == null ? 2.0F : (float) a.getValue());
                if (e.isRemoved()) return;
            } else if (reach < 12 && f.getTarget() == null) {
                f.getNavigation().moveTo(e.getX(), e.getY(), e.getZ(), 1.0);
            }
        }
    }

    static void gone(SiegeEngineEntity e) {
        SiegeTow.letGo(e);
        SiegeCrews.releaseAll(e);
        LIVE.remove(e.getUUID());
    }

    // ------------------------------------------------------------------ a tick of it

    static void tick(ServerLevel level, SiegeEngineEntity e) {
        if (LIVE.get(e.getUUID()) != e) LIVE.put(e.getUUID(), e);            // [siege408] itself, not what stood here before its ground slept
        com.jrpetty.mcassistant.entity.SiegeTrain.engine(level, e);
        if (e.isRemoved()) return;
        long now = level.getGameTime();
        Engine k = e.kind();
        // Players' hands: each counts a while after it last lent one, while it stays near.
        e.players.entrySet().removeIf(en -> {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(en.getKey());
            return p == null || p.level() != level || p.distanceToSqr(e) > PLAYER_NEAR * PLAYER_NEAR || now - en.getValue() > PLAYER_HAND;
        });
        if (now % 20 == e.getId() % 20) SiegeCrews.muster(level, e);
        int folk = SiegeCrews.atPosts(level, e);
        if (e.stagedHands > 0 && now < e.stagedUntil) folk += e.stagedHands;    // operator staging: stand-in hands
        int hands = folk + e.players.size();
        if (e.hands() != hands) e.setHands(hands);
        if (now % 20 == (e.getId() + 10) % 20) beset(level, e);
        if (e.isRemoved()) return;
        // [tow] Hitched, or being set up where it was set down: nothing wound, nothing shot (a shot already let go plays out).
        boolean moved = SiegeTow.held(e, now) && e.state() != SiegeEngineEntity.State.FIRING && e.state() != SiegeEngineEntity.State.BUILDING
            && e.state() != SiegeEngineEntity.State.PACKING;
        if (moved) {
            if (!SiegeTow.hitched(e) && e.haulTo == null && now % 20 == 0) e.status = capital(SiegeTow.whyHeld(e)) + ".";
        } else switch (e.state()) {
            case BUILDING -> assemble(level, e, hands);
            case PACKING -> dismantle(level, e, hands);                         // [siege408] taken apart again for the road
            case IDLE -> {
                if (folk > 0 && e.order != SiegeEngineEntity.Order.CEASE) {
                    if (k == Engine.RAM) e.setState(SiegeEngineEntity.State.READY);
                    else startWinding(e);
                }
            }
            case WINDING -> SiegeLoading.tick(level, e);                        // [loading] its drill, a step at a time
            case READY -> {
                if (k == Engine.RAM) ram(level, e, hands);
                else ready(level, e, folk);
            }
            case FIRING -> firing(level, e, now);
            default -> { }
        }
        // A crew short of shot sends to the stores for more.
        if (e.town != null && k.throwsShot() && (now + e.getId()) % 200 == 0 && folk > 0 && e.state() != SiegeEngineEntity.State.PACKING
            && (pileTotal(e) < 3 || k == Engine.CANNON && e.powder < POWDER_A_BALL)) {
            int got = supply(level, e, 6);
            if (got > 0) e.status = got + " more shot carried up.";
        }
        if (now % 5 == 0) refreshViewers(level, e);
    }

    static void assemble(ServerLevel level, SiegeEngineEntity e, int hands) {
        float rate = (1.0F + hands) / (e.player != null ? ASSEMBLE : UNPACK);
        if (e.player != null && hands == 0) rate = 1.0F / 60;                 // a player's own goes up by itself, quickly
        else if (hands == 0 && e.town != null) {                              // [siege408] a town's lies in its parts till its crew are at it
            if (level.getGameTime() % 40 == 0) e.status = "In its parts, waiting for a crew to put it together.";
            return;
        }
        e.setBuild(e.build() + rate);
        if (level.getGameTime() % 7 == 0) {
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8F, 0.8F + level.random.nextFloat() * 0.3F);
            SiegeImpact.near(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState()),
                e.getX(), e.getY() + e.getBbHeight() * e.build(), e.getZ(), 4, e.getBbWidth() * 0.3, 0.2, e.getBbWidth() * 0.3, 0.05);
        }
        if (level.getGameTime() % 13 == 0) level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.25F, 1.6F);
        if (e.build() >= 1.0F) {
            e.setState(SiegeEngineEntity.State.IDLE);
            e.status = e.kind().title + " assembled and ready to " + (e.kind() == Engine.RAM ? "push." : "wind.") + " Tie a lead to pull it; hitch horses to haul faster.";
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.6F, 0.9F);
            // [siegecraft] The last pin driven home: the frame settles on its wheels with a thump and a puff of sawdust.
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1.0F, 0.8F);
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.WOOD_FALL, SoundSource.BLOCKS, 1.2F, 0.6F);
            SiegeImpact.near(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState()),
                e.getX(), e.getY() + 0.2, e.getZ(), 24, e.getBbWidth() * 0.5, 0.1, e.getBbWidth() * 0.5, 0.15);
            SiegeImpact.near(level, ParticleTypes.POOF, e.getX(), e.getY() + 0.3, e.getZ(), 10, e.getBbWidth() * 0.5, 0.1, e.getBbWidth() * 0.5, 0.02);
            SiegeImpact.near(level, ParticleTypes.HAPPY_VILLAGER, e.getX(), e.getY() + e.getBbHeight() * 0.7, e.getZ(), 8, e.getBbWidth() * 0.4, 0.4, e.getBbWidth() * 0.4, 0);
        }
    }

    /**
     * [siege408] Taken apart for the road: the shot out of it first, then the pins knocked out and the timbers handed down, by
     * whoever is at it (nobody: it stands as it is). Down to its parts, they go on the army's wagon, or into the stores.
     */
    static void dismantle(ServerLevel level, SiegeEngineEntity e, int hands) {
        long now = level.getGameTime();
        if (hands == 0) {
            if (now % 40 == 0) e.status = "To be packed up: waiting for hands.";
            return;
        }
        if (e.wind() > 0) e.setWind(Math.max(0, e.wind() - 0.05F));
        e.setBuild(e.build() - (1.0F + hands) / UNPACK);
        if (now % 7 == 0) {
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 0.7F, 0.9F + level.random.nextFloat() * 0.3F);
            SiegeImpact.near(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState()),
                e.getX(), e.getY() + e.getBbHeight() * e.build(), e.getZ(), 4, e.getBbWidth() * 0.3, 0.2, e.getBbWidth() * 0.3, 0.05);
        }
        if (now % 13 == 0) level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.6F, 0.9F);
        if (now % 20 == 0) e.status = "Being packed up (" + Math.round((1 - e.build()) * 100) + "%).";
        if (e.build() <= 0.0F) com.jrpetty.mcassistant.entity.SiegeTrain.packed(level, e);
    }

    /** [siege408] The word to pack it up: it stops where it is in its work, and its crew take it apart. */
    static void packUp(SiegeEngineEntity e) {
        if (e.state() == SiegeEngineEntity.State.PACKING || e.state() == SiegeEngineEntity.State.BROKEN) return;
        e.order = SiegeEngineEntity.Order.CEASE;
        e.target = null;
        e.targetEntity = null;
        e.haulTo = null;
        e.fetching = null;
        e.oneShot = false;
        if (e.isLeashed()) e.dropLeash(true, e.hitchLead);
        if (e.state() == SiegeEngineEntity.State.FIRING) e.firing = null;
        e.setStep(null);
        e.setHeave(false);
        e.setState(SiegeEngineEntity.State.PACKING);
        e.status = "To be packed up.";
    }

    /** [loading] Its drill begun (from where it was left, if it was left half-loaded). */
    static void startWinding(SiegeEngineEntity e) {
        if (e.state() == SiegeEngineEntity.State.IDLE) SiegeLoading.begin(e);
    }

    /** The crew's skill (0 to 1): its folk's drill at this engine, a player's steady 0.7. */
    static double skill(ServerLevel level, SiegeEngineEntity e) {
        double sum = 0;
        int n = 0;
        for (UUID u : e.crew) {
            if (!SiegeCrews.atPost(u)) continue;
            sum += Math.min(1.0, 0.35 + 0.08 * e.drill.getOrDefault(u, 0));
            n++;
        }
        for (UUID u : e.players.keySet()) {
            sum += 0.7;
            n++;
        }
        return n == 0 ? 0.3 : sum / n;
    }

    /** Wound: a folk crew loads and, firing at will on a target, aims and lets go. */
    static void ready(ServerLevel level, SiegeEngineEntity e, int folk) {
        if (e.loaded() == null) {
            // Ready with nothing in it (a world from before the drills): the drill again.
            SiegeLoading.reset(e);
            e.setState(SiegeEngineEntity.State.IDLE);
            return;
        }
        if (e.order != SiegeEngineEntity.Order.AT_WILL || e.loaded() == null || folk == 0) return;
        Vec3 t = currentTarget(level, e);
        if (t == null) return;
        if (!aimAt(level, e, t)) {
            e.status = "The target is out of reach.";
            return;
        }
        if (Math.abs(Mth.wrapDegrees(e.getYRot() - e.aimYaw())) < 0.75F) fire(level, e, null);
    }

    @Nullable
    static Vec3 currentTarget(ServerLevel level, SiegeEngineEntity e) {
        if (e.targetEntity != null) {
            Entity t = level.getEntity(e.targetEntity);
            if (t != null && t.isAlive()) return t.position();
            e.targetEntity = null;
        }
        return e.target;
    }

    static void firing(ServerLevel level, SiegeEngineEntity e, long now) {
        Engine k = e.kind();
        int since = e.now() - e.firedAt();
        int release = SiegeEngineEntity.releaseDelay(k);
        if (k == Engine.CANNON && since > 0 && since < release) {
            // The fuse, sparking down to the touch-hole.
            Vec3 touch = e.position().add(e.muzzle().subtract(e.position()).multiply(-0.3, 0, -0.3)).add(0, 1.15, 0);
            level.sendParticles(ParticleTypes.SMALL_FLAME, touch.x, touch.y, touch.z, 1, 0.02, 0.02, 0.02, 0.01);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, touch.x, touch.y, touch.z, 2, 0.05, 0.05, 0.05, 0.08);
            if (since % 4 == 0) level.playSound(null, touch.x, touch.y, touch.z, SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 0.4F, 1.6F);
        }
        if (since == release && e.firing != null) release(level, e);
        if (since >= SiegeEngineEntity.settleTicks(k)) {
            e.setState(SiegeEngineEntity.State.IDLE);
            e.setWind(0.0F);
            e.firing = null;
            SiegeLoading.reset(e);                                              // [loading] the drill again from the top
        }
    }

    // ------------------------------------------------------------------ the actions

    /** A player lends a hand at winding (or a folk crew is set to it): winding begins. Why not, or null. */
    @Nullable
    static String wind(ServerLevel level, SiegeEngineEntity e, @Nullable ServerPlayer p) {
        if (e.kind() == Engine.RAM) {
            // A ram is not wound: a hand at it pushes and swings it (on a gate it is set on).
            if (e.state() == SiegeEngineEntity.State.BUILDING) return "it is still being put together";
            if (e.state() == SiegeEngineEntity.State.PACKING) return "it is being packed up";
            if (p != null) e.players.put(p.getUUID(), level.getGameTime());
            if (e.state() == SiegeEngineEntity.State.IDLE) e.setState(SiegeEngineEntity.State.READY);
            if (e.gate == null) e.status = "A hand on the ram: set it on a gate to push it there.";
            return null;
        }
        String no = whyNotWind(e);
        if (no != null) return no;
        if (p != null) return SiegeLoading.fromScreen(level, e, p);         // [loading] the step done by the player's hand
        startWinding(e);
        return null;
    }

    @Nullable
    static String whyNotWind(SiegeEngineEntity e) {
        String held = SiegeTow.whyHeld(e);
        if (held != null && e.state() != SiegeEngineEntity.State.BUILDING) return held;
        return switch (e.state()) {
            case BUILDING -> "it is still being put together";
            case PACKING -> "it is being packed up";
            case FIRING -> "it is firing";
            case READY -> e.kind() == Engine.RAM ? "a ram is not wound: push it to a gate" : "it is already loaded";
            case BROKEN -> "it is broken";
            default -> e.kind() == Engine.RAM ? "a ram is not wound: push it to a gate" : null;
        };
    }

    /**
     * [loading] Load this shot: it is the next to go in, and its drill is begun (a player does the step in hand from the
     * screen, out of the pack or the engine's own store). Why not, or null.
     */
    @Nullable
    static String load(ServerLevel level, SiegeEngineEntity e, @Nullable ServerPlayer p, @Nullable Ammo want) {
        if (want != null && e.kind().takes(want)) e.next = want;
        String no = whyNotLoad(e, p, want);
        if (no != null) return no;
        if (p != null) return SiegeLoading.fromScreen(level, e, p);
        startWinding(e);
        return null;
    }

    @Nullable
    static String whyNotLoad(SiegeEngineEntity e, @Nullable ServerPlayer p, @Nullable Ammo want) {
        if (!e.kind().throwsShot()) return "a ram takes no shot";
        if (e.state() == SiegeEngineEntity.State.BUILDING) return "it is still being put together";
        if (e.state() == SiegeEngineEntity.State.FIRING) return "it is firing";
        if (e.loaded() != null) return "it is already loaded (" + e.loaded().word + ")";
        if (e.state() == SiegeEngineEntity.State.WINDING && e.step() != null && e.step().need != SiegeLoading.Need.SHOT && e.step().need != SiegeLoading.Need.POWDER) return null;
        Ammo a = want != null ? want : e.next;
        if (!e.kind().takes(a)) return "a " + e.kind().title.toLowerCase(Locale.ROOT) + " doesn't take " + a.word + "s";
        if (e.pile[a.ordinal()] > 0) return null;
        if (p != null && (p.getAbilities().instabuild || findSlot(p, SiegeRegistry.ammoItem(a)) >= 0)) return null;
        return "no " + a.word + " in your pack or its pile";
    }

    static void loadFromPile(ServerLevel level, SiegeEngineEntity e, @Nullable Ammo want) {
        Ammo a = want;
        if (a == null) {
            a = e.pile[e.next.ordinal()] > 0 ? e.next : null;
            for (Ammo x : Ammo.values()) if (a == null && e.kind().takes(x) && e.pile[x.ordinal()] > 0) a = x;
        }
        if (a == null || e.pile[a.ordinal()] <= 0) return;
        e.pile[a.ordinal()]--;
        e.setLoaded(a);
        e.syncPile();
        loadedSound(level, e);
    }

    static void loadedSound(ServerLevel level, SiegeEngineEntity e) {
        Vec3 m = e.position();
        level.playSound(null, m.x, m.y + 1, m.z, e.loaded() == Ammo.BOLT ? SoundEvents.CROSSBOW_LOADING_END.value() : SoundEvents.STONE_PLACE,
            SoundSource.BLOCKS, 1.0F, 0.7F);
    }

    static int findSlot(ServerPlayer p, net.minecraft.world.item.Item item) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(item)) return i;
        return -1;
    }

    /** Let it go. Why not, or null. {@code by}: the player who pulled the pin (counts as a hand), or null. */
    @Nullable
    static String fire(ServerLevel level, SiegeEngineEntity e, @Nullable ServerPlayer by) {
        String no = whyNotFire(e);
        if (no != null) return no;
        if (by != null) e.players.put(by.getUUID(), level.getGameTime());
        e.firing = e.loaded();
        e.setFiredAt(e.now());
        e.setState(SiegeEngineEntity.State.FIRING);
        Engine k = e.kind();
        // The pin pulled: the trebuchet's trigger, the mangonel's latch, the ballista's claw, the cannon's linstock.
        switch (k) {
            case TREBUCHET -> {
                level.playSound(null, e.getX(), e.getY() + 1, e.getZ(), SoundEvents.TRIPWIRE_CLICK_OFF, SoundSource.BLOCKS, 1.5F, 0.6F);
                level.playSound(null, e.getX(), e.getY() + 4, e.getZ(), SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 2.0F, 0.5F);
            }
            case MANGONEL -> level.playSound(null, e.getX(), e.getY() + 1, e.getZ(), SoundEvents.TRIPWIRE_CLICK_OFF, SoundSource.BLOCKS, 1.2F, 0.8F);
            case CANNON -> level.playSound(null, e.getX(), e.getY() + 1, e.getZ(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
            default -> { }
        }
        e.status = switch (k) {
            case CANNON -> "Fuse lit!";
            default -> "Loose!";
        };
        return null;
    }

    @Nullable
    static String whyNotFire(SiegeEngineEntity e) {
        if (!e.kind().throwsShot()) return "a ram is swung, not fired: push it to a gate";
        String held = SiegeTow.whyHeld(e);
        if (held != null && e.state() != SiegeEngineEntity.State.BUILDING && e.state() != SiegeEngineEntity.State.FIRING) return held;
        return switch (e.state()) {
            case BUILDING -> "it is still being put together";
            case PACKING -> "it is being packed up";
            case FIRING -> "it is firing";
            case IDLE -> "load it first: " + SiegeLoading.cycle(e.kind())[0].label.toLowerCase(Locale.ROOT);
            case WINDING -> e.step() == null ? "it is still being loaded"
                : "it is still being loaded: " + e.step().label.toLowerCase(Locale.ROOT) + " (" + Math.round(e.stepProgress() * 100) + "%)";
            case BROKEN -> "it is broken";
            case READY -> e.loaded() == null ? "load a shot first" : e.kind() == Engine.CANNON && e.charged <= 0 ? "there is no charge in it" : null;
        };
    }

    /** The shot leaves it: the muzzle at its bearing, the crew's spread on its aim, the wind on its flight. */
    static void release(ServerLevel level, SiegeEngineEntity e) {
        Engine k = e.kind();
        Ammo a = e.firing;
        e.firing = null;
        e.setLoaded(null);
        e.charged = 0;
        double skill = skill(level, e);
        double windX = 0, windZ = 0;
        if (SiegeConfig.wind() && !e.steadyForTests) {
            double[] w = wind(level);
            windX = w[0];
            windZ = w[1];
        }
        double spread = e.steadyForTests ? 0 : Ballistics.spread(k.spread, skill, Math.max(1, e.hands()), k.crew, Math.hypot(windX, windZ) * 0.3);
        float yaw = e.getYRot();
        double pitch = k.pitch(e.controlA(), e.controlB()) + level.random.nextGaussian() * spread;
        double speed = k.speed(e.controlA(), e.controlB()) * (1.0 + (e.steadyForTests ? 0 : level.random.nextGaussian() * spread * 0.004));
        double[] v = Ballistics.velocity(speed, pitch, yaw + level.random.nextGaussian() * spread);
        Vec3 from = e.muzzle(yaw);
        SiegeShot shot = new SiegeShot(SiegeRegistry.SHOT.get(), level);
        shot.setAmmo(a);
        shot.engine = k;
        shot.town = e.town;
        shot.player = e.player;
        shot.engineId = e.getUUID();
        shot.setPos(from.x, from.y, from.z);
        shot.launch(new Vec3(v[0], v[1], v[2]));
        shot.setWind(windX, windZ);
        if (e.player != null) {
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(e.player);
            if (owner != null) shot.setOwner(owner);
        }
        level.addFreshEntity(shot);
        e.shots++;
        if (e.oneShot) {
            e.oneShot = false;
            e.order = SiegeEngineEntity.Order.HOLD;
        }
        for (UUID u : e.crew) if (SiegeCrews.atPost(u)) e.drill.merge(u, 1, Integer::sum);
        releaseEffects(level, e, from);
        e.status = "Away! " + capital(a.word) + " in the air.";
        for (UUID u : e.watchers) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(u);
            if (p == null) continue;
            CompoundTag t = new CompoundTag();
            t.putString("op", "watch");
            t.putInt("shot", shot.getId());
            SiegeNetwork.tell(p, t);
        }
    }

    static void releaseEffects(ServerLevel level, SiegeEngineEntity e, Vec3 from) {
        Engine k = e.kind();
        double x = e.getX(), y = e.getY(), z = e.getZ();
        switch (k) {
            case TREBUCHET -> {
                level.playSound(null, from.x, from.y, from.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.BLOCKS, 4.0F, 0.4F);
                level.playSound(null, from.x, from.y, from.z, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.BLOCKS, 3.0F, 0.7F);
                level.playSound(null, x, y + 2, z, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 2.0F, 0.5F);
                level.playSound(null, x, y, z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1.0F, 0.4F);
                SiegeImpact.burst(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState()), x, y + 0.2, z, 40, 1.5, 0.1, 1.5, 0.15);
                SiegeImpact.burst(level, ParticleTypes.POOF, x, y + 0.3, z, 20, 1.6, 0.1, 1.6, 0.05);
            }
            case MANGONEL -> {
                level.playSound(null, from.x, from.y, from.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.BLOCKS, 3.0F, 0.6F);
                level.playSound(null, x, y + 2, z, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.BLOCKS, 2.5F, 0.6F);
                SiegeImpact.burst(level, ParticleTypes.POOF, from.x, from.y - 0.5, from.z, 8, 0.3, 0.2, 0.3, 0.05);
            }
            case BALLISTA -> {
                level.playSound(null, from.x, from.y, from.z, SoundEvents.CROSSBOW_SHOOT, SoundSource.BLOCKS, 3.0F, 0.6F);
                level.playSound(null, from.x, from.y, from.z, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 2.0F, 0.5F);
                level.playSound(null, from.x, from.y, from.z, SoundEvents.TRIDENT_THROW.value(), SoundSource.BLOCKS, 2.0F, 0.6F);
            }
            case CANNON -> {
                level.playSound(null, from.x, from.y, from.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 10.0F, 0.6F);
                level.playSound(null, from.x, from.y, from.z, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, SoundSource.BLOCKS, 8.0F, 0.5F);
                level.playSound(null, from.x, from.y, from.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 3.0F, 1.6F);
                double[] dir = Ballistics.velocity(1, e.controlA(), e.getYRot());
                SiegeImpact.burst(level, ParticleTypes.FLASH, from.x, from.y, from.z, 1, 0, 0, 0, 0);
                SiegeImpact.burst(level, ParticleTypes.FLAME, from.x + dir[0] * 0.5, from.y + dir[1] * 0.5, from.z + dir[2] * 0.5, 30, 0.25, 0.25, 0.25, 0.12);
                SiegeImpact.burst(level, ParticleTypes.EXPLOSION, from.x + dir[0] * 1.2, from.y + dir[1] * 1.2, from.z + dir[2] * 1.2, 3, 0.4, 0.3, 0.4, 0);
                SiegeImpact.burst(level, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, from.x + dir[0] * 1.5, from.y, from.z + dir[2] * 1.5, 40, 1.4, 0.6, 1.4, 0.02);
                SiegeImpact.burst(level, ParticleTypes.LARGE_SMOKE, from.x + dir[0] * 2, from.y, from.z + dir[2] * 2, 50, 1.0, 0.5, 1.0, 0.08);
                e.setRecoilAt(e.now());
                e.setBack(1.0F);                                                // [loading] rolled back on its trucks: to be run out again
                CompoundTag t = new CompoundTag();
                t.putString("op", "impact");
                t.putDouble("x", from.x);
                t.putDouble("y", from.y);
                t.putDouble("z", from.z);
                t.putFloat("w", 0.9F);
                t.putInt("ammo", -1);
                for (ServerPlayer p : level.players()) if (p.distanceToSqr(from) < 256 * 256) SiegeNetwork.tell(p, t);
            }
            default -> { }
        }
    }

    /** The wind over this level now: a slow, wandering lean on a shot (blocks a tick a tick), a little stronger in a storm. */
    static double[] wind(ServerLevel level) {
        double t = level.getGameTime() / 2400.0;
        double angle = Math.sin(t * 0.7 + level.getSeed() % 1000) * Math.PI + t * 0.3;
        double strength = 0.0006 + 0.0005 * Math.sin(t * 1.9) + (level.isThundering() ? 0.0012 : level.isRaining() ? 0.0005 : 0);
        return new double[]{ Math.cos(angle) * Math.max(0, strength), Math.sin(angle) * Math.max(0, strength) };
    }

    // ------------------------------------------------------------------ the aim

    /** Set its controls and bearing (clamped to what it can do). */
    static void aim(SiegeEngineEntity e, float yaw, double a, double b) {
        e.setControls(a, b);
        e.setAimYaw(yaw);
    }

    /**
     * Aim it at this spot: its bearing to it, and the controls that put a shot down there (SiegeSpec.Engine.solve, then
     * walked in to the landing the world gives, ground and walls and all). False when it is out of reach.
     */
    static boolean aimAt(ServerLevel level, SiegeEngineEntity e, Vec3 t) {
        Engine k = e.kind();
        if (!k.throwsShot()) return false;
        float yaw = (float) (Mth.atan2(-(t.x - e.getX()), t.z - e.getZ()) * Mth.RAD_TO_DEG);
        Ammo ammo = e.loaded() != null ? e.loaded() : e.next;
        Vec3 m = e.muzzleAt(yaw, e.controlA());
        double dist = Math.hypot(t.x - m.x, t.z - m.z);
        double[] s = k.solve(dist, m.y - t.y, ammo, e.controlA(), e.controlB());
        if (s == null) return false;
        // The muzzle moves with the elevation: once more from where it will be.
        m = e.muzzleAt(yaw, s[0]);
        dist = Math.hypot(t.x - m.x, t.z - m.z);
        double[] s2 = k.solve(dist, m.y - t.y, ammo, s[0], s[1]);
        if (s2 != null) s = s2;
        aim(e, yaw, s[0], s[1]);
        return true;
    }

    // ------------------------------------------------------------------ the ram

    /** Set a ram on a gate: its crew pushes it there and swings it till the gate breaks. */
    static String ram(SiegeEngineEntity e, BlockPos gate) {
        if (e.kind() != Engine.RAM) return "only a battering ram batters a gate";
        e.gate = gate.immutable();
        e.gateDown = false;
        e.haulBest = Double.MAX_VALUE;
        e.haulSince = 0;
        e.order = SiegeEngineEntity.Order.AT_WILL;
        if (e.state() == SiegeEngineEntity.State.IDLE) e.setState(SiegeEngineEntity.State.READY);
        e.status = "Set on the gate at " + gate.toShortString() + ".";
        return "";
    }

    static void ram(ServerLevel level, SiegeEngineEntity e, int hands) {
        if (e.gate == null || e.gateDown || e.order == SiegeEngineEntity.Order.CEASE) return;
        if (hands <= 0) {
            e.status = "The ram wants a crew to push it.";
            return;
        }
        Vec3 g = Vec3.atBottomCenterOf(e.gate);
        double dx = g.x - e.getX(), dz = g.z - e.getZ();
        double d = Math.hypot(dx, dz);
        float yaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        e.setAimYaw(yaw);
        double reach = 2.2;                                     // the head of the log, out in front of its frame
        if (d > reach) {
            // Pushed along by its crew, at a walk for a full crew.
            double speed = 0.05 * Math.min(1.0, hands / (double) Engine.RAM.crew) + 0.02;
            Vec3 step = new Vec3(dx / d * speed, 0, dz / d * speed);
            // [siege408] Up against something: a step to one side and then the other till it is past; no nearer for a long while, it is stuck.
            if (d < e.haulBest - 0.5 || e.haulSince == 0) {
                e.haulBest = d;
                e.haulSince = level.getGameTime();
            }
            long held = level.getGameTime() - e.haulSince;
            if (held > 60) {
                double sideways = held / 80 % 2 == 0 ? 1 : -1;
                step = step.scale(0.5).add(-dz / d * speed * sideways, 0, dx / d * speed * sideways);
            }
            if (held > RAM_STUCK) {
                e.status = "The ram is stuck on the way to the gate.";
                e.order = SiegeEngineEntity.Order.CEASE;
                return;
            }
            e.setDeltaMovement(step.x, e.getDeltaMovement().y, step.z);
            e.move(net.minecraft.world.entity.MoverType.SELF, e.getDeltaMovement());
            if (level.getGameTime() % 10 == 0) level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.WOOD_STEP, SoundSource.BLOCKS, 1.0F, 0.5F);
            e.status = "Pushing the ram up to the gate (" + (int) Math.ceil(d - reach) + " blocks).";
            return;
        }
        int since = e.now() - e.blowAt();
        int every = SiegeEngineEntity.ramEvery(hands, e.heave);
        if (since < every) return;
        boolean big = e.heave;
        e.setBlowAt(e.now());
        e.blows++;
        blow(level, e, big);
        // In their rhythm: three blows, then all of them together on a long draw back (a heave), a great blow.
        e.setHeave(e.blows % 4 == 3);
    }

    /** [ram] A player at the ram swings with its crew: just before it strikes, it makes the next a heave. */
    static boolean rammedByHand(ServerLevel level, SiegeEngineEntity e, ServerPlayer p) {
        wind(level, e, p);
        int every = SiegeEngineEntity.ramEvery(Math.max(1, e.hands()), e.heave);
        int left = every - (e.now() - e.blowAt());
        p.swing(InteractionHand.MAIN_HAND, true);
        if (!e.heave && left >= 0 && left <= 12) {
            e.setHeave(true);
            p.displayClientMessage(Component.literal("Heave! All together: a great blow.").withStyle(ChatFormatting.GOLD), true);
        } else {
            p.displayClientMessage(Component.literal("Swinging the ram with them (right-click just before it strikes for a heave).").withStyle(ChatFormatting.YELLOW), true);
        }
        return true;
    }

    /** One blow of the ram on the gate ({@code big}: a heave, twice the blow): every gate block before its head takes it; the gate gives at last. */
    static void blow(ServerLevel level, SiegeEngineEntity e, boolean big) {
        BlockPos g = e.gate;
        int blows = e.town != null ? com.jrpetty.mcassistant.entity.InventionArms.gateBlows(e.town, 10) : 6;
        List<BlockPos> leaves = gateBlocks(level, g);
        boolean allowed = forbid(level, g, e.town, e.player) == null;
        if (allowed) WallSections.rammed(level, g, e.getYRot(), blows, e.town);
        int broke = 0;
        for (BlockPos p : leaves) {
            BlockState st = level.getBlockState(p);
            double hp = SiegeDamage.health(level, p, st);
            if (Double.isInfinite(hp) || hp <= 0) continue;
            if (!allowed) continue;
            if (SiegeDamage.strike(level, p, (hp / blows + 0.01) * (big ? 2 : 1))) {
                level.levelEvent(2001, p, net.minecraft.world.level.block.Block.getId(st));
                level.destroyBlock(p, false);
                broke++;
            }
        }
        Vec3 h = Vec3.atCenterOf(g);
        level.playSound(null, h.x, h.y, h.z, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.BLOCKS, 4.0F, 0.5F);
        level.playSound(null, h.x, h.y, h.z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1.5F, 0.4F);
        if (big) {
            level.playSound(null, h.x, h.y, h.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.2F, 0.5F);
            level.playSound(null, h.x, h.y, h.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 2.5F, 0.5F);
            SiegeImpact.burst(level, ParticleTypes.CLOUD, h.x, h.y - 0.6, h.z, 14, 0.6, 0.3, 0.6, 0.04);
        }
        SiegeImpact.burst(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), h.x, h.y, h.z, 30, 0.5, 0.7, 0.5, 0.2);
        SiegeImpact.burst(level, ParticleTypes.POOF, h.x, h.y - 0.3, h.z, 6, 0.4, 0.2, 0.4, 0.02);
        CompoundTag t = new CompoundTag();
        t.putString("op", "impact");
        t.putDouble("x", h.x);
        t.putDouble("y", h.y);
        t.putDouble("z", h.z);
        t.putFloat("w", 0.35F);
        t.putInt("ammo", -2);
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(h) < 64 * 64) SiegeNetwork.tell(p, t);
        if (!allowed) {
            e.status = "The ram strikes, but the gate can't be broken: " + forbid(level, g, e.town, e.player) + ".";
            return;
        }
        boolean standing = false;
        for (BlockPos p : leaves) if (!level.getBlockState(p).isAir()) standing = true;
        if (!standing || broke > 0 && gateBlocks(level, g).isEmpty()) {
            e.gateDown = true;
            e.status = "The gate is down after " + e.blows + " blows!";
            level.playSound(null, h.x, h.y, h.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 5.0F, 0.6F);
            for (Consumer<SiegeEngineEntity> c : GATE_HEARD) com.jrpetty.mcassistant.Guard.run("siege gate heard", () -> c.accept(e));
        } else {
            e.status = big ? "Heave! A great blow on the gate (" + e.blows + ")." : "Blow " + e.blows + " on the gate.";
        }
    }

    /** The nearest door or gate ahead of a ram (within sixteen blocks, in front of it), or null. */
    @Nullable
    static BlockPos gateAhead(ServerLevel level, SiegeEngineEntity e) {
        double r = Math.toRadians(e.getYRot());
        double fx = -Math.sin(r), fz = Math.cos(r);
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        BlockPos c = e.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-16, -2, -16), c.offset(16, 3, 16))) {
            BlockState st = level.getBlockState(p);
            if (!(st.getBlock() instanceof DoorBlock || st.getBlock() instanceof FenceGateBlock)) continue;
            double dx = p.getX() + 0.5 - e.getX(), dz = p.getZ() + 0.5 - e.getZ();
            double along = dx * fx + dz * fz, across = Math.abs(dx * fz - dz * fx);
            if (along < 0.5 || across > Math.max(2.5, along * 0.5)) continue;
            double d = dx * dx + dz * dz;
            if (d < bd) {
                bd = d;
                best = p.immutable();
            }
        }
        return best;
    }

    /** The gate's leaves: the doors, gates and planks of a gateway at and about this block (its two halves, its pair). */
    static List<BlockPos> gateBlocks(ServerLevel level, BlockPos g) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(g.offset(-1, -1, -1), g.offset(1, 2, 1))) {
            BlockState st = level.getBlockState(p);
            if (st.getBlock() instanceof DoorBlock || st.getBlock() instanceof FenceGateBlock
                || st.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock || p.equals(g) && !st.isAir()) out.add(p.immutable());
        }
        return out;
    }

    // ------------------------------------------------------------------ who may strike where

    /**
     * Why a shot (or a ram) from this side may not break blocks here, or null if it may. {@code town}: the engine's town;
     * {@code player}: the player whose engine it is (or who works it).
     */
    @Nullable
    public static String forbid(ServerLevel level, BlockPos at, @Nullable UUID town, @Nullable UUID player) {
        if (!SiegeConfig.damage()) return "siege damage is switched off on this server";
        BlockPos spawn = level.getSharedSpawnPos();
        int r = SiegeConfig.spawnRadius();
        if (r > 0 && level.dimension() == net.minecraft.world.level.Level.OVERWORLD
            && Math.abs(at.getX() - spawn.getX()) <= r && Math.abs(at.getZ() - spawn.getZ()) <= r) return "too near the world's spawn";
        UUID side = town != null ? town : player != null ? SiegeTown.townOf(player) : null;
        // Every town whose ground it is: struck if the side is at war with any of them (or lays siege to one); a neutral town's
        // claim over a castle under siege does not shelter it.
        java.util.List<UUID> owners = SiegeConfig.claims() ? SiegeTown.ownersAt(level, at) : java.util.List.of();
        if (!owners.isEmpty()) {
            if (side != null) {
                for (UUID o : owners) if (Wars.atWar(side, o) || side.equals(SiegeTown.besiegedBy(o))) return null;
                if (owners.contains(side)) return "that's our own ground";
            }
            UUID owner = SiegeTown.ownerAt(level, at);
            if (owner == null || !owners.contains(owner)) owner = owners.get(0);
            return SiegeTown.name(owner) + "'s ground, and " + (side == null ? "you are" : SiegeTown.name(side) + " is") + " not at war with it";
        }
        if (side != null && !Wars.enemies(side).isEmpty()) return null;
        if (player != null) return SiegeConfig.playerUse() ? null : "this server allows engines to break blocks only in a war";
        return town == null ? null : SiegeTown.name(town) + " is not at war";
    }

    // ------------------------------------------------------------------ what happened

    static void impacted(ServerLevel level, SiegeImpact.Impact i) {
        LAST.add(i);
        while (LAST.size() > 32) LAST.remove(0);
        if (i.engineId() != null) {
            SiegeEngineEntity e = LIVE.get(i.engineId());
            if (e != null) {
                double d = e.position().distanceTo(Vec3.atCenterOf(i.at()));
                e.status = String.format(Locale.ROOT, "Landed %.0f blocks off: %s", d,
                    i.refused() != null ? "nothing broken (" + i.refused() + ")"
                        : i.broken() > 0 ? i.broken() + " blocks broken" + (i.cracked() > 0 ? ", " + i.cracked() + " cracked" : "")
                        : i.cracked() > 0 ? i.cracked() + " blocks cracked" : "it held");
                if (i.struck() > 0) e.status += ", " + i.struck() + " struck";
                e.status += ".";
            }
        }
        SiegeCrews.duck(level, Vec3.atCenterOf(i.at()));
        for (Consumer<SiegeImpact.Impact> c : IMPACT_HEARD) com.jrpetty.mcassistant.Guard.run("siege impact heard", () -> c.accept(i));
    }

    // ------------------------------------------------------------------ a player at it

    /**
     * A player uses the engine ({@code at}: where on it, from its middle, if known). Sneaking: shot onto its pile, powder
     * into a cannon's keg, an empty hand the aim screen. Otherwise the step of its drill done by hand with what is held
     * (SiegeLoading), out-of-order told why; a ram is lent a hand (a timed swing a heave); else the aim screen.
     */
    static boolean used(ServerPlayer p, SiegeEngineEntity e, InteractionHand hand, @Nullable Vec3 at) {
        ItemStack held = p.getItemInHand(hand);
        Ammo a = SiegeEngineEntity.ammoOf(held);
        ServerLevel level = p.serverLevel();
        // [hurt] Doused with a bucket of water while it burns; set alight with flint and steel or a fire charge (a cannon's
        // own side lights its touch-hole with the flint, never its carriage).
        if (e.isOnFire() && held.is(Items.WATER_BUCKET)) {
            e.clearFire();
            if (!p.hasInfiniteMaterials()) p.setItemInHand(hand, new ItemStack(Items.BUCKET));
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.0F, 1.0F);
            SiegeImpact.near(level, ParticleTypes.LARGE_SMOKE, e.getX(), e.getY() + 1, e.getZ(), 12, 0.8, 0.5, 0.8, 0.02);
            e.status = "The fire put out.";
            return true;
        }
        boolean flint = held.is(Items.FLINT_AND_STEEL), charge = held.is(Items.FIRE_CHARGE);
        if ((flint || charge) && (e.kind() != Engine.CANNON || charge || !mayTakeDown(p, e))) {
            e.igniteForSeconds(8.0F);
            if (flint) held.hurtAndBreak(1, p, hand == InteractionHand.MAIN_HAND ? net.minecraft.world.entity.EquipmentSlot.MAINHAND : net.minecraft.world.entity.EquipmentSlot.OFFHAND);
            else if (!p.hasInfiniteMaterials()) held.shrink(1);
            level.playSound(null, e.getX(), e.getY(), e.getZ(), flint ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
            e.struckBy = p.getUUID();
            e.struckAt = level.getGameTime();
            e.status = "Set alight by " + p.getName().getString() + "!";
            return true;
        }
        // [siege408] In its parts, or being taken down to them: a hand lent for a few seconds, as good as one of its crew.
        boolean parts = e.state() == SiegeEngineEntity.State.BUILDING || e.state() == SiegeEngineEntity.State.PACKING;
        if (parts && !p.isShiftKeyDown() && held.isEmpty() && hand == InteractionHand.MAIN_HAND && mayHelp(p, e)) {
            e.players.put(p.getUUID(), level.getGameTime());
            p.swing(hand, true);
            p.displayClientMessage(Component.literal((e.state() == SiegeEngineEntity.State.PACKING ? "Packing up the " : "Putting together the ")
                + e.kind().title.toLowerCase(Locale.ROOT) + ": " + Math.round((e.state() == SiegeEngineEntity.State.PACKING ? 1 - e.build() : e.build()) * 100) + "%"), true);
            return true;
        }
        if (!p.isShiftKeyDown() && e.kind() == Engine.RAM && held.isEmpty() && hand == InteractionHand.MAIN_HAND && e.gate != null && !e.gateDown) {
            return rammedByHand(level, e, p);
        }
        if (!p.isShiftKeyDown() && e.kind().throwsShot()) {
            if (hand != InteractionHand.MAIN_HAND && held.isEmpty()) return false;
            String no = SiegeLoading.byHand(level, e, p, held, at);
            if (no == null) return true;
            if (!no.isEmpty()) {
                p.displayClientMessage(Component.literal(no).withStyle(ChatFormatting.RED), true);
                return true;
            }
            if (!held.isEmpty() && a == null && !SiegeEngineEntity.powder(held)) return false;
        }
        if (a != null && e.kind().takes(a)) {
            int room = SiegeEngineEntity.PILE_MOST - pileTotal(e);
            int n = Math.min(room, p.isShiftKeyDown() ? held.getCount() : 1);
            if (n <= 0) {
                p.displayClientMessage(Component.literal("Its pile is full (" + SiegeEngineEntity.PILE_MOST + ").").withStyle(ChatFormatting.YELLOW), true);
                return true;
            }
            e.pile[a.ordinal()] += n;
            e.next = a;
            if (!p.getAbilities().instabuild) held.shrink(n);
            e.syncPile();
            p.displayClientMessage(Component.literal(n + " " + a.word + (n == 1 ? "" : "s") + " put on its pile (" + e.pile[a.ordinal()] + ").").withStyle(ChatFormatting.GREEN), true);
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 0.8F, 0.8F);
            return true;
        }
        if (a != null) {
            p.displayClientMessage(Component.literal("A " + e.kind().title.toLowerCase(Locale.ROOT) + " doesn't take " + a.word + "s.").withStyle(ChatFormatting.RED), true);
            return true;
        }
        if (SiegeEngineEntity.powder(held) && e.kind() == Engine.CANNON) {
            int n = Math.min(SiegeEngineEntity.POWDER_MOST - e.powder, p.isShiftKeyDown() ? held.getCount() : 1);
            e.powder += Math.max(0, n);
            if (!p.getAbilities().instabuild) held.shrink(Math.max(0, n));
            e.syncPile();
            p.displayClientMessage(Component.literal("Powder in the keg: " + e.powder + ".").withStyle(ChatFormatting.GREEN), true);
            return true;
        }
        if (hand != InteractionHand.MAIN_HAND) return false;
        open(p, e);
        return true;
    }

    static void open(ServerPlayer p, SiegeEngineEntity e) {
        VIEWING.put(p.getUUID(), e.getUUID());
        CompoundTag t = state(p.serverLevel(), e, p);
        t.putString("op", "open");
        SiegeNetwork.tell(p, t);
    }

    static void refreshViewers(ServerLevel level, SiegeEngineEntity e) {
        for (Map.Entry<UUID, UUID> v : VIEWING.entrySet()) {
            if (!v.getValue().equals(e.getUUID())) continue;
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(v.getKey());
            if (p == null || p.level() != level || p.distanceToSqr(e) > 24 * 24) {
                VIEWING.remove(v.getKey());
                continue;
            }
            CompoundTag t = state(level, e, p);
            t.putString("op", "state");
            SiegeNetwork.tell(p, t);
        }
    }

    /** Everything the aim screen shows: the engine, its round, its pile, its aim, where that lands and whether it may strike. */
    static CompoundTag state(ServerLevel level, SiegeEngineEntity e, @Nullable ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        t.putInt("id", e.getId());
        t.putInt("kind", e.kind().ordinal());
        t.putInt("state", e.state().ordinal());
        t.putFloat("wind", e.wind());
        t.putInt("loaded", e.loaded() == null ? -1 : e.loaded().ordinal());
        t.putIntArray("pile", e.pile.clone());
        t.putInt("powder", e.powder);
        t.putInt("next", e.next.ordinal());
        t.putDouble("a", e.controlA());
        t.putDouble("b", e.controlB());
        t.putFloat("yaw", e.aimYaw());
        t.putInt("hands", e.hands());
        t.putInt("crew", e.crew.size());
        t.putFloat("health", e.health());
        t.putFloat("build", e.build());
        t.putString("status", e.status);
        t.putInt("order", e.order.ordinal());
        t.putInt("shots", e.shots);
        t.putDouble("skill", skill(level, e));
        // [loading] Its drill: the step it is at, how far, what it wants; the charge in it, and a cannon's carriage.
        SiegeLoading.Step st = e.step();
        t.putInt("step", st == null ? -1 : st.ordinal());
        t.putFloat("prog", e.stepProgress());
        t.putInt("charged", e.charged);
        t.putFloat("back", e.back());
        if (st != null) t.putString("needs", st.needWords(e.kind()));
        if (p != null) {
            t.putInt("mine", findCount(p, e));
            t.putBoolean("watching", e.watchers.contains(p.getUUID()));
            t.putBoolean("helping", e.players.containsKey(p.getUUID()));
            String w = whyNotWind(e), l = whyNotLoad(e, p, null), f = whyNotFire(e);
            if (w != null) t.putString("noWind", w);
            if (l != null) t.putString("noLoad", l);
            if (f != null) t.putString("noFire", f);
        }
        if (e.kind().throwsShot()) {
            SiegeAim.Arc arc = SiegeAim.predict(level, e, null);
            if (arc.landing() != null) {
                t.putDouble("lx", arc.landing().x);
                t.putDouble("ly", arc.landing().y);
                t.putDouble("lz", arc.landing().z);
                t.putDouble("range", arc.range());
                t.putInt("ticks", arc.ticks());
                String no = forbid(level, BlockPos.containing(arc.landing()), e.town, e.player != null ? e.player : p == null ? null : p.getUUID());
                if (no != null) t.putString("protected", no);
                // [walls] How worn the stretch of wall it lands on is (or -1: no wall there).
                UUID side = e.town != null ? e.town : e.player != null ? SiegeTown.townOf(e.player) : p != null ? SiegeTown.townOf(p.getUUID()) : null;
                int wear = WallSections.wearAt(level, BlockPos.containing(arc.landing()), e.position().subtract(arc.landing()), side);
                if (wear != -1) t.putInt("wall", wear);
            }
            double[] reach = e.kind().reach(e.loaded() != null ? e.loaded() : e.next);
            t.putDouble("reachLo", reach[0]);
            t.putDouble("reachHi", reach[1]);
        }
        if (e.gate != null) t.putLong("gate", e.gate.asLong());
        t.putBoolean("gateDown", e.gateDown);
        return t;
    }

    static int findCount(ServerPlayer p, SiegeEngineEntity e) {
        int n = 0;
        for (Ammo a : Ammo.values()) if (e.kind().takes(a)) n += p.getInventory().countItem(SiegeRegistry.ammoItem(a));
        return n;
    }

    /** The aim screen's asks. */
    public static void asked(ServerPlayer p, CompoundTag t) {
        ServerLevel level = p.serverLevel();
        Entity en = level.getEntity(t.getInt("id"));
        if (!(en instanceof SiegeEngineEntity e) || p.distanceToSqr(e) > 24 * 24) return;
        String op = t.getString("op");
        String no = null;
        switch (op) {
            case "aim" -> {
                aim(e, t.getFloat("yaw"), t.getDouble("a"), t.getDouble("b"));
                e.players.put(p.getUUID(), level.getGameTime());
            }
            case "wind" -> no = wind(level, e, p);
            case "load" -> no = load(level, e, p, t.contains("ammo") ? Ammo.of(t.getInt("ammo")) : null);
            case "fire" -> no = fire(level, e, p);
            case "next" -> {
                Ammo a = Ammo.of(t.getInt("ammo"));
                if (e.kind().takes(a)) e.next = a;
            }
            case "watch" -> {
                e.watchers.remove(p.getUUID());
                if (t.getBoolean("on")) e.watchers.add(p.getUUID());
            }
            case "order" -> {
                e.order = SiegeEngineEntity.Order.values()[Mth.clamp(t.getInt("order"), 0, 2)];
                if (e.order == SiegeEngineEntity.Order.AT_WILL && t.contains("tx")) e.target = new Vec3(t.getDouble("tx"), t.getDouble("ty"), t.getDouble("tz"));
            }
            case "ram" -> {
                BlockPos g = gateAhead(level, e);
                if (g == null) no = "there is no door or gate ahead of it within sixteen blocks";
                else {
                    ram(e, g);
                    e.players.put(p.getUUID(), level.getGameTime());
                }
            }
            case "close" -> VIEWING.remove(p.getUUID());
            case "open" -> VIEWING.put(p.getUUID(), e.getUUID());
            default -> { }
        }
        if (no != null) e.status = "Can't " + op + ": " + no + ".";
        if (!"close".equals(op)) refreshViewers(level, e);
    }

    /** First time a player puts an engine up: what to do with it, over the hotbar. */
    static void firstHint(ServerPlayer p, Engine k) {
        CompoundTag d = p.getPersistentData();
        String key = "mca_siege_hint_" + k.id();
        if (d.getBoolean(key)) return;
        d.putBoolean(key, true);
        String text = switch (k) {
            case RAM -> "Battering ram: use it to set it on a gate (look at the gate), then stand by it to push. Folk crews push it for an army.";
            case CANNON -> "Cannon: serve it step by step with a right-click each: a water bucket to swab, gunpowder, a wad, a ball, then an empty hand to ram, run out, prime and lay; fire with flint and steel. Sneak-use to stock its pile and keg or aim it.";
            default -> k.title + ": hold right-click on it to wind, then a right-click with its shot to load, step by step (the next step shows when you look at it). Sneak-use to stock its pile or aim it.";
        };
        p.displayClientMessage(Component.literal(text + " Tie a lead to pull it; hitch horses to haul faster.").withStyle(ChatFormatting.YELLOW), false);
    }

    // ------------------------------------------------------------------ tests

    /** Tests: wound and loaded with this shot, now. */
    public static void readyForTests(SiegeEngineEntity e, Ammo a) {
        e.setBuild(1.0F);
        SiegeLoading.completeAll(e, a);
    }

    /** Tests: no spread and no wind on its shots, and its body turned to its bearing at once. */
    public static void steadyForTests(SiegeEngineEntity e) {
        e.steadyForTests = true;
        e.setYRot(e.aimYaw());
        e.yRotO = e.aimYaw();
    }

    /** Tests: every hand on its crew as drilled as this many shots at it (a practised crew from the first). */
    public static void drillForTests(SiegeEngineEntity e, int shots) {
        for (UUID u : e.crew) e.drill.put(u, shots);
    }

    /** Tests: let it go now (as the screen's Fire). Why not, or null. */
    @Nullable
    public static String fireForTests(SiegeEngineEntity e) {
        return fire((ServerLevel) e.level(), e, null);
    }

    /** Tests: a shot thrown from here at this velocity, as though by this engine kind of this side. */
    public static SiegeShot shootForTests(ServerLevel level, Engine kind, Ammo a, Vec3 from, Vec3 velocity, @Nullable UUID town, @Nullable UUID player) {
        SiegeShot shot = new SiegeShot(SiegeRegistry.SHOT.get(), level);
        shot.setAmmo(a);
        shot.engine = kind;
        shot.town = town;
        shot.player = player;
        shot.setPos(from.x, from.y, from.z);
        shot.launch(velocity);
        level.addFreshEntity(shot);
        return shot;
    }

    /** The last impacts (newest last). */
    public static List<SiegeImpact.Impact> lastImpacts() {
        return List.copyOf(LAST);
    }

    // ------------------------------------------------------------------ looking them up

    public static List<SiegeEngineEntity> all(ServerLevel level) {
        List<SiegeEngineEntity> out = new ArrayList<>();
        for (SiegeEngineEntity e : LIVE.values()) if (!e.isRemoved() && e.level() == level) out.add(e);
        return out;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static ListTag none() {
        return new ListTag();
    }

    static Collection<UUID> crewOf(SiegeEngineEntity e) {
        return e.crew;
    }
}
