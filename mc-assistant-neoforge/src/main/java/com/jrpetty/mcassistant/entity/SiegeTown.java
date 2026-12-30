package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.InventionTree.Invention;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [siege] What the siege engines (entity/siege) ask of a town, opened to them from here: the town's stores and armoury
 * (out of which every engine and every shot is honestly made and carried), its inventions (the tech tree's gate on the
 * engines), its hands (TownJobs, a folk walking to the work), its chronicle, and the war it is in. A thin door: each line
 * hands to the class that owns the thing.
 */
public final class SiegeTown {

    private SiegeTown() {}

    /** How many of what matches the town's stores hold, and its armoury. */
    public static int stock(ServerLevel level, UUID town, Predicate<ItemStack> what) {
        Villages.Village v = Villages.get(town);
        return v == null ? 0 : Crafts.stock(level, v, what) + WarWorks.inArmoury(level, town, what);
    }

    /** Take {@code n} of what matches out of the town's armoury first, then its stores: true if all of them came. */
    public static boolean take(ServerLevel level, UUID town, Predicate<ItemStack> what, int n) {
        Villages.Village v = Villages.get(town);
        if (v == null || stock(level, town, what) < n) return false;
        for (int i = 0; i < n; i++) {
            ItemStack one = WarWorks.takeArms(level, v, what);
            if (one.isEmpty()) return false;
        }
        return true;
    }

    /** [siege408] One of what matches out of the armoury or the stores, itself (a worn engine as worn as it is); empty if there is none. */
    public static ItemStack takeOne(ServerLevel level, UUID town, Predicate<ItemStack> what) {
        Villages.Village v = Villages.get(town);
        return v == null || stock(level, town, what) < 1 ? ItemStack.EMPTY : WarWorks.takeArms(level, v, what);
    }

    /** [siege408] A shot (or a measure of powder) for an engine: out of its army's wagons if it is on campaign, else the town's stores. */
    public static boolean shot(ServerLevel level, UUID town, @Nullable String battle, net.minecraft.world.item.Item it) {
        Armies.Army a = SiegeTrain.armyOf(town, battle);
        return a != null ? a.use(it, 1) : take(level, town, s -> s.is(it), 1);
    }

    /** Take {@code n} of what matches out of the stores only (makings for the works): true if all came. */
    public static boolean takeMakings(ServerLevel level, UUID town, Predicate<ItemStack> what, int n) {
        Villages.Village v = Villages.get(town);
        return v != null && Crafts.stock(level, v, what) >= n && Crafts.take(level, v, what, n);
    }

    /** How many of what matches the stores alone hold. */
    public static int stores(ServerLevel level, UUID town, Predicate<ItemStack> what) {
        Villages.Village v = Villages.get(town);
        return v == null ? 0 : Crafts.stock(level, v, what);
    }

    /** Into the stores (back from the field, or made). */
    public static void store(ServerLevel level, UUID town, ItemStack s) {
        Villages.Village v = Villages.get(town);
        if (v != null && !s.isEmpty()) Crafts.store(level, v, s);
    }

    /** Does the town know this invention? */
    public static boolean knows(@Nullable UUID town, Invention i) {
        return Inventions.known(town, i);
    }

    /** A hand of the town's at this work now (walking there if need be: TownJobs). */
    public static boolean atWork(ServerLevel level, UUID town, String works, BlockPos at, String what) {
        Villages.Village v = Villages.get(town);
        return v != null && TownJobs.atWork(level, v, works, at, what);
    }

    /** A line in the town's chronicle. */
    public static void tell(ServerLevel level, UUID town, String text) {
        Villages.tell(town, level.getDayTime() / 24000L, text);
    }

    public static String name(@Nullable UUID town) {
        return town == null ? "nobody" : Villages.name(town);
    }

    /** The town whose ground this is, or null (its plan's reach, and the lands it holds). */
    @Nullable
    public static UUID ownerAt(ServerLevel level, BlockPos p) {
        Villages.Village v = TownBlocks.townAt(level, p);
        if (v != null) return v.id();
        return Borders.on() ? Borders.owner(level, p) : null;
    }

    /** The town a player is a citizen of (the first, if it has more than one), or null. */
    @Nullable
    public static UUID townOf(UUID player) {
        for (Villages.Village v : Villages.every()) if (Citizens.is(v.id(), player)) return v.id();
        return null;
    }

    /** Is this town on a war footing (at war, or on its guard)? */
    public static Wars.Footing footing(@Nullable UUID town) {
        return WarFooting.footing(town);
    }

    /** The town's folk (loaded, in this level). */
    public static List<VillageFolkEntity> folk(ServerLevel level, UUID town) {
        return level.getEntitiesOfClass(VillageFolkEntity.class, Villages.get(town) == null ? new net.minecraft.world.phys.AABB(BlockPos.ZERO)
            : new net.minecraft.world.phys.AABB(Villages.get(town).centre()).inflate(160), f -> town.equals(f.ownerId()) && f.isAlive());
    }

    /** Where the town's heart is, or null. */
    @Nullable
    public static BlockPos heart(@Nullable UUID town) {
        Villages.Village v = Villages.get(town);
        return v == null ? null : v.centre();
    }

    /** [siege408] Has this player joined that town's army? */
    public static boolean fightsFor(net.minecraft.server.level.ServerPlayer p, @Nullable UUID town) {
        return town != null && town.equals(Armies.sideOf(p));
    }

    /** [siege408] May this folk be called on to a crew: nobody in an army's ranks but a man of the line or the reserve on his feet. */
    public static boolean mayCrew(VillageFolkEntity f) {
        Armies.Fighter x = Armies.fighter(f.getUUID());
        return x == null || !x.down() && x.rank == Armies.Rank.NONE && x.order != Armies.Order.CAPTIVE
            && (x.role == com.jrpetty.mcassistant.village.BattleModel.Role.LINE || x.role == com.jrpetty.mcassistant.village.BattleModel.Role.RESERVE);
    }

    /** Is this folk in an army in the field? */
    public static boolean inArmy(VillageFolkEntity f) {
        return Armies.inLine(f);
    }

    /** Play a body's action (FolkAction): the crew's heave, haul and carry, for the client to draw. */
    public static void act(VillageFolkEntity f, String act, int ticks) {
        FolkAction.Act a = FolkAction.Act.named(act);
        if (a != null) FolkAction.play(f, a, ticks);
    }

    /** [siege] A block come down as rubble (stone as cobble, some as gravel): the sappers' rule (SiegeWorks). */
    public static net.minecraft.world.level.block.state.BlockState rubble(net.minecraft.world.level.block.state.BlockState st, boolean gravel) {
        return SiegeWorks.rubble(st, gravel);
    }

    /** [siege] The hand at these town works now (TownJobs), or null. */
    @Nullable
    public static VillageFolkEntity handAt(ServerLevel level, UUID town, String works) {
        return TownJobs.handAt(level, town, works);
    }

    /** [siege] The level the town stands in, or null. */
    @Nullable
    public static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimOf(@Nullable UUID town) {
        Villages.Village v = Villages.get(town);
        return v == null ? null : v.dim();
    }

    /** [siege] Every town whose ground this is: each whose plan reaches it, the mine's ground, the border's owner. */
    public static List<UUID> ownersAt(ServerLevel level, BlockPos p) {
        List<UUID> out = new java.util.ArrayList<>();
        for (Villages.Village v : Villages.every()) {
            if (!v.dim().equals(level.dimension())) continue;
            int reach = CityGrowth.reach(v.id()) + 8;
            if (Math.abs(p.getX() - v.centre().getX()) <= reach && Math.abs(p.getZ() - v.centre().getZ()) <= reach) out.add(v.id());
        }
        Villages.Village mine = MineGround.villageAt(level, p);
        if (mine != null && !out.contains(mine.id())) out.add(mine.id());
        UUID border = Borders.on() ? Borders.owner(level, p) : null;
        if (border != null && !out.contains(border)) out.add(border);
        return out;
    }

    /** [siege] The town laying siege to this one, or null. */
    @Nullable
    public static UUID besiegedBy(@Nullable UUID town) {
        if (town == null) return null;
        SiegeWorks.Siege s = SiegeWorks.against(town);
        return s == null ? null : s.attacker;
    }

    /**
     * [tow] A draught animal of the town's to haul an engine: a horse, a mule or a donkey it owns (bred or gentled at its
     * stables), grown, well, near {@code at} and free (not ridden, not on a lead, not out with a rider, in a wagon's shafts
     * or being handled): the strongest first, a horse before a mule before a donkey. Null if it has none to spare.
     */
    @Nullable
    public static net.minecraft.world.entity.animal.horse.AbstractHorse draught(ServerLevel level, @Nullable UUID town, BlockPos at, double within) {
        if (town == null) return null;
        net.minecraft.world.entity.animal.horse.AbstractHorse best = null;
        int bestRank = -1;
        for (var h : level.getEntitiesOfClass(net.minecraft.world.entity.animal.horse.AbstractHorse.class, new net.minecraft.world.phys.AABB(at).inflate(within, 8, within),
                x -> Stables.kind(x) && Stables.ours(x, town) && !x.isBaby() && !x.isVehicle() && !x.isLeashed() && !Riding.taken(x.getUUID())
                    && !Stables.handled(x.getUUID()) && x.getHealth() > x.getMaxHealth() * 0.5F)) {
            int rank = h instanceof net.minecraft.world.entity.animal.horse.Horse ? 2 : h instanceof net.minecraft.world.entity.animal.horse.Mule ? 1 : 0;
            if (rank > bestRank) {
                bestRank = rank;
                best = h;
            }
        }
        return best;
    }

    /** [siege] Is this folk an enemy of that town in arms: its own town at war with it, and in an army or with a weapon or a bow in hand? */
    public static boolean enemyInArms(VillageFolkEntity f, @Nullable UUID town) {
        UUID own = f.ownerId();
        if (town == null || own == null || own.equals(town) || !f.isAlive() || f.isBaby() || !Wars.atWar(own, town)) return false;
        if (Armies.yielded(f)) return false;
        net.minecraft.world.item.Item held = f.getMainHandItem().getItem();
        return inArmy(f) || held instanceof net.minecraft.world.item.SwordItem || held instanceof net.minecraft.world.item.AxeItem
            || held instanceof net.minecraft.world.item.ProjectileWeaponItem || held instanceof net.minecraft.world.item.TridentItem;
    }

    /** [siege] A bowman's arrow loosed at this spot (out of its own quiver, as in a volley). Whether it shot. */
    public static boolean loose(ServerLevel level, VillageFolkEntity archer, net.minecraft.world.phys.Vec3 at) {
        return Armies.loose(level, archer, at.x, at.y, at.z, 2.0F);
    }
}
