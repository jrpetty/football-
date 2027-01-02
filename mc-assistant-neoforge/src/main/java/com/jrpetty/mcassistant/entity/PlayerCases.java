package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.ClueBlock;
import com.jrpetty.mcassistant.detective.Facts;
import com.jrpetty.mcassistant.detective.Lead;
import com.jrpetty.mcassistant.detective.Lines;
import com.jrpetty.mcassistant.detective.Recall;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [suspects] A player's crime that no folk saw plainly becomes a detective case (Mystery), as a folk's does: a killing,
 * an attack from behind, a theft from a folk's house or a shop, damage to what the town built. What folk saw plainly
 * stays with the justice code (a fine, a warrant: Justice, PlayerLaw, Laws), never both.
 *
 * <p><b>Fair evidence, from what the player really did.</b> Its boot prints along the steps it really took (PlayerTrail),
 * blood with it for a killing; the wound, which says what sort of weapon (and so who carried one); the weapon itself,
 * with blood on it, or the goods, marked as the case's in its pack (a search finds them: it can rinse the blade in water,
 * or stash the goods, and they are gone from it); anything it dropped near the scene; what folk who glimpsed it at a
 * distance made out (its armour, its colour, its height: never its name, never a face); the hour. The suspects are the
 * town's grown folk and every player in the town about then: an innocent player is on the list too, and clears itself
 * by saying truly where it was (PlayerSuspects).
 */
@EventBusSubscriber(modid = com.jrpetty.mcassistant.McAssistantMod.MODID)
final class PlayerCases {

    private PlayerCases() {}

    /** The operator's stage: this player's next deed counts as unseen (a crime "by" the nearest player, for the camera). */
    @Nullable static volatile UUID STAGED;

    /** What a player last broke (Laws.onBreak, just before the offence): {pos, state}. */
    static final Map<UUID, Object[]> BROKE = new ConcurrentHashMap<>();
    /** By player: its latest case and the game time, so one spree of breaking or taking is one case. */
    private static final Map<UUID, long[]> RECENT = new ConcurrentHashMap<>();

    static void resetForTests() {
        STAGED = null;
        BROKE.clear();
        RECENT.clear();
    }

    static boolean staged(Player p) {
        UUID s = STAGED;
        return s != null && s.equals(p.getUUID());
    }

    static boolean enabled() {
        return Justice.enabled();
    }

    /** An attack nobody else saw, and the victim not facing whoever struck it (or the stage says so). */
    static boolean unseenAttack(ServerLevel level, Player p, VillageFolkEntity victim) {
        if (staged(p)) return true;
        for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(Witness.SIGHT),
                o -> o != victim && !o.isBaby() && !o.isShowcase() && Witness.sees(o, p))) return false;
        Vec3 look = victim.getViewVector(1.0F).normalize();
        Vec3 to = p.getEyePosition().subtract(victim.getEyePosition()).normalize();
        return look.dot(to) < 0.3;
    }

    // ------------------------------------------------------------------ a player as the town saw it

    /** A player as anybody could have seen it at the hour: its armour, its colour, its height; not its sex or face. */
    static Facts factsOf(ServerPlayer p, boolean accounted, String carrying) {
        float scale = p.getScale();
        int height = scale < 0.9F ? 0 : scale < 0.97F ? 1 : scale < 1.04F ? 2 : scale < 1.15F ? 3 : 4;
        int build = 1;
        ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST), legs = p.getItemBySlot(EquipmentSlot.LEGS);
        ItemStack worn = !chest.isEmpty() ? chest : legs;
        String material = material(worn);
        String outfit = material.isEmpty() ? "plain clothes" : switch (material) {
            case "leather" -> "a leather tunic";
            case "chainmail" -> "chainmail";
            case "iron" -> "iron armour";
            case "golden" -> "gold armour";
            case "diamond" -> "diamond armour";
            case "netherite" -> "netherite armour";
            case "turtle" -> "a turtle shell";
            default -> material + " armour";
        };
        int colour = dyed(worn);
        if (colour < 0) colour = dyed(p.getItemBySlot(EquipmentSlot.HEAD));
        if (colour < 0) colour = PlayerLooks.colour(p.getUUID());
        int boot = Math.max(4, Math.min(10, 5 + height + (int) (p.getUUID().getLeastSignificantBits() & 1)));
        boolean limp = p.getHealth() < p.getMaxHealth() * 0.7F;
        return new Facts(p.getUUID(), Belonging.called(p), true, 30, height, build, -1, -1, 0, "PLAYER:" + (material.isEmpty() ? "plain" : material),
            outfit, colour, false, carrying, limp, boot, 0, 0, false, accounted, 0L, 0, true);
    }

    /** The armour's material, by its name ("iron", "leather"), or "". */
    static String material(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof net.minecraft.world.item.ArmorItem)) return "";
        String path = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        int i = path.lastIndexOf('_');
        return i > 0 ? path.substring(0, i) : path;
    }

    /** A dyed thing's colour as the nearest dye, or -1. */
    static int dyed(ItemStack s) {
        var c = s.isEmpty() ? null : s.get(DataComponents.DYED_COLOR);
        return c == null ? -1 : nearestDye(c.rgb());
    }

    static int nearestDye(int rgb) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (DyeColor d : DyeColor.values()) {
            int c = d.getTextureDiffuseColor() & 0xFFFFFF;
            double dr = ((c >> 16) & 255) - ((rgb >> 16) & 255), dg = ((c >> 8) & 255) - ((rgb >> 8) & 255), db = (c & 255) - (rgb & 255);
            double dd = dr * dr * 0.3 + dg * dg * 0.59 + db * db * 0.11;
            if (dd < bd) { bd = dd; best = d.getId(); }
        }
        return best;
    }

    /** What sort of weapon a thing is, as a wound shows it: blade, axe, tool, bow, trident, thrown, fists, other. */
    static String category(ItemStack held, @Nullable Entity direct) {
        if (direct instanceof net.minecraft.world.entity.projectile.AbstractArrow) return "bow";
        if (direct instanceof net.minecraft.world.entity.projectile.Projectile) return "thrown";
        Item it = held.getItem();
        if (held.isEmpty()) return "fists";
        if (it instanceof SwordItem) return "blade";
        if (it instanceof AxeItem) return "axe";
        if (it instanceof TridentItem) return "trident";
        if (it instanceof DiggerItem) return "tool";
        if (it instanceof BowItem || it instanceof CrossbowItem) return "bow";
        return "other";
    }

    static String categoryWords(String c) {
        return switch (c) {
            case "blade" -> "a blade";
            case "axe" -> "an axe";
            case "tool" -> "a heavy tool";
            case "bow" -> "a bow";
            case "trident" -> "a trident";
            case "thrown" -> "something to throw";
            default -> "something heavy";
        };
    }

    /** Everything this player carries, by weapon sort. */
    static Set<String> carries(Player p) {
        Set<String> out = new HashSet<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty()) continue;
            String c = category(s, null);
            if (!c.equals("other")) out.add(c);
        }
        return out;
    }

    /** What a folk has to hand, by weapon sort: what it holds, else what its trade carries. */
    static String carries(VillageFolkEntity f) {
        String c = category(f.getMainHandItem(), null);
        if (!c.equals("fists") && !c.equals("other")) return c;
        AssistantEntity.StationTask t = f.stationTask();
        if (t == null) return "fists";
        return switch (t) {
            case COOK, SHOP, HUNT, GUARD -> "blade";
            case WOOD -> "axe";
            case SMITH, SMELT, MINE, CAVE, FARM -> "tool";
            case FLETCHER -> "bow";
            default -> "fists";
        };
    }

    // ------------------------------------------------------------------ the case

    /**
     * A case with this player its culprit: the suspects (grown folk and the players about), where each was at the hour,
     * whoever glimpsed it, and the hour itself. The kind's own evidence is added by the caller.
     */
    static Mystery open(ServerLevel level, Villages.Village v, ServerPlayer p, Mystery.Kind kind, BlockPos where, @Nullable VillageFolkEntity victim,
                        String victimName, String carrying) {
        long now = level.getDayTime();
        Mystery m = new Mystery(Detective.nextId(), v.id(), kind, now, where.immutable(), Justice.placeOf(level, v, where),
            victim == null ? null : victim.getUUID(), victimName);
        if (victim != null) { m.victimLook = victim.clientLook(); m.victimMarks = victim.clientMarks(); }
        m.culprits.add(p.getUUID());
        m.culpritNames.add(Belonging.called(p));
        m.players.add(p.getUUID());
        m.motive = kind.violent() ? Mystery.Motive.GRUDGE : kind == Mystery.Kind.VANDALISM ? Mystery.Motive.THRILL : Mystery.Motive.GREED;
        m.truth = factsOf(p, false, carrying);
        Detective.add(m);
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity o) || o.isBaby() || o.isShowcase() || !o.isAlive()) continue;
            if (victim != null && o.getUUID().equals(victim.getUUID())) continue;
            m.stood.put(o.getUUID(), o.blockPosition().asLong());
            boolean accounted = o.isSleeping() || o.distanceToSqr(Vec3.atCenterOf(where)) > 64 * 64;
            m.suspects.add(Detective.factsOf(o, accounted, ""));
        }
        addPlayers(level, v, m, where, victim);
        if (m.suspect(p.getUUID()) == null) { m.suspects.add(m.truth); m.stood.put(p.getUUID(), p.blockPosition().asLong()); }
        glimpses(level, v, m, p, victim);
        for (Mystery.Sighting s : m.sightings) {
            if (s.recall.detail() < 1) continue;
            List<Lead> leads = Lead.of(s.recall, m.truth);
            if (leads.isEmpty()) continue;
            String said = s.recall.describe(new Random(s.who.hashCode() ^ m.id));
            add(m, "witness", s.name + " saw somebody from a way off: \"" + said + "\"", leads, false, null, s.who, s.name, "");
        }
        Set<UUID> accounted = new HashSet<>();
        for (Facts s : m.suspects) if (s.accounted()) accounted.add(s.id());
        if (!accounted.isEmpty()) {
            boolean night = Math.floorMod(now, 24000L) >= 13000;
            add(m, "hour", "It happened " + (night ? "after dark" : "in daylight") + ", at " + hourWords(now) + ": whoever did it was in town and up and about.",
                List.of(Lead.unaccounted(accounted, "in town and about at the hour")), false, null, null, "", "");
        }
        RECENT.put(p.getUUID(), new long[]{ m.id, level.getGameTime() });
        PlayerTrail.follow(p, m.id);
        Crime.changed();
        Detective.changed();
        return m;
    }

    /** "nine in the evening". */
    static String hourWords(long t) {
        int h = (int) ((Math.floorMod(t, 24000L) / 1000 + 6) % 24);
        int twelve = h % 12 == 0 ? 12 : h % 12;
        String[] n = { "", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve" };
        String part = h < 5 ? "at night" : h < 12 ? "in the morning" : h < 17 ? "in the afternoon" : h < 21 ? "in the evening" : "at night";
        if (h == 0) return "midnight";
        if (h == 12) return "midday";
        return "about " + n[twelve] + " " + part;
    }

    /**
     * The players in the town about then (the last two minutes), as suspects: each as it is, where it stood, whom it was
     * with (the nearest within eight blocks), and a folk that saw it there. For a folk's crime too (Misdeeds).
     */
    static void addPlayers(ServerLevel level, Villages.Village v, Mystery m, BlockPos where, @Nullable VillageFolkEntity victim) {
        if (level.getServer() == null) return;
        for (UUID u : PlayerTrail.present(level, v.id(), level.getGameTime() - 2400)) {
            ServerPlayer sp = level.getServer().getPlayerList().getPlayer(u);
            if (sp == null || sp.isSpectator() || Laws.exempt(sp) && !m.culprits.contains(u)) continue;
            if (m.suspect(u) != null) continue;
            boolean here = sp.level() == level && v.id().equals(PlayerTrail.townAt(level, sp.blockPosition()));
            boolean accounted = !here || sp.distanceToSqr(Vec3.atCenterOf(where)) > 64 * 64;
            Facts f = m.culprits.contains(u) ? m.truth : factsOf(sp, accounted, "");
            m.suspects.add(f);
            m.players.add(u);
            if (!here) continue;
            m.stood.put(u, sp.blockPosition().asLong());
            UUID best = null;
            double bd = 8 * 8 + 1;
            for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, sp.getBoundingBox().inflate(8),
                    o -> o.isAlive() && !o.isBaby() && !o.isShowcase() && o != victim)) {
                double d = o.distanceToSqr(sp);
                if (d < bd) { bd = d; best = o.getUUID(); }
            }
            for (ServerPlayer o : level.players()) {
                if (o == sp || o.isSpectator()) continue;
                double d = o.distanceToSqr(sp);
                if (d < bd) { bd = d; best = o.getUUID(); }
            }
            if (best != null) m.with.put(u, best);
            for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, sp.getBoundingBox().inflate(Witness.SIGHT),
                    o -> o != victim && !o.isBaby() && !o.isShowcase() && Witness.sees(o, sp))) { m.seenBy.put(u, o.getUUID()); break; }
        }
    }

    /** Folk who glimpsed the player from further than plain sight (out to twice it): what each made out, no name. */
    static void glimpses(ServerLevel level, Villages.Village v, Mystery m, ServerPlayer p, @Nullable VillageFolkEntity victim) {
        int light = level.getMaxLocalRawBrightness(p.blockPosition());
        double seconds = switch (m.kind) {
            case MURDER -> 2.0;
            case ASSAULT -> 1.5;
            case VANDALISM -> 2.5;
            default -> 1.5;
        };
        for (VillageFolkEntity w : level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(Witness.SIGHT * 2),
                o -> o.isAlive() && !o.isSleeping() && !o.isBaby() && !o.isShowcase() && o != victim)) {
            double d = w.distanceTo(p);
            if (d > Witness.SIGHT * 2 || !w.hasLineOfSight(p)) continue;
            Vec3 look = w.getViewVector(1.0F).normalize();
            Vec3 to = p.getEyePosition().subtract(w.getEyePosition()).normalize();
            boolean facing = look.dot(to) >= 0.3;
            Recall rc = Recall.perceive(m.truth, new Recall.Seeing(d, light, seconds, facing, m.kind.violent(), false));
            if (rc == null) continue;
            m.sightings.add(new Mystery.Sighting(w.getUUID(), w.displayNameCap(), false, rc));
            w.persona().remember(m.time / 24000L, "I saw something at " + m.place + ", from a way off", 3);
        }
    }

    /** A clue on the case, numbered in turn. */
    static Mystery.Clue add(Mystery m, String kind, String text, List<Lead> leads, boolean strong, @Nullable BlockPos at, @Nullable UUID holder,
                            String holderName, String evidence) {
        Mystery.Clue c = new Mystery.Clue(m.clues.size() + 1, kind, text, "", leads, strong, at, holder, holderName, evidence);
        m.clues.add(c);
        return c;
    }

    /** The suspects who carried this sort of weapon at the hour (the culprit among them). */
    static Set<UUID> carriers(ServerLevel level, Mystery m, String category) {
        Set<UUID> out = new HashSet<>();
        if (level.getServer() == null) return out;
        for (Facts f : m.suspects) {
            if (m.players.contains(f.id())) {
                ServerPlayer sp = level.getServer().getPlayerList().getPlayer(f.id());
                if (sp != null && carries(sp).contains(category)) out.add(f.id());
            } else {
                VillageFolkEntity o = Civics.find(level, f.id());
                if (o != null && carries(o).equals(category)) out.add(f.id());
            }
        }
        if (m.culprit() != null) out.add(m.culprit());
        return out;
    }

    /** The weapon, marked as the case's in the player's pack (blood on it): a search finds it, a rinse in water clears it. */
    static void weapon(ServerLevel level, Mystery m, ServerPlayer p, ItemStack weapon, String category) {
        if (weapon.isEmpty()) return;
        Misdeeds.mark(weapon, m.id, "");
        String what = weapon.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
        m.secret = "the " + what;
        add(m, "weapon_person", Casework.cap(what) + ", with blood on it, carried by " + m.truth.name() + ".",
            List.of(Lead.named(p.getUUID(), m.truth.name())), true, null, null, "", "weapon");
        String wound = Bodies.wounds(m.cause);
        Set<UUID> who = carriers(level, m, category);
        if (!category.equals("fists") && !category.equals("other")) {
            add(m, "wound", "The wound: " + wound + " Whoever did it had " + categoryWords(category) + " on them.",
                List.of(Lead.motive(who, "carried " + categoryWords(category))), false, null, null, "", "");
        }
    }

    // ------------------------------------------------------------------ the kinds

    /** A killing nobody saw plainly (Justice.died). */
    static Mystery murder(ServerLevel level, Villages.Village v, ServerPlayer p, VillageFolkEntity dead, @Nullable Entity direct, int intent,
                          List<Justice.JCase> silenced) {
        ItemStack held = p.getMainHandItem();
        String cat = category(held, direct);
        ItemStack weapon = held;
        if (cat.equals("bow")) {
            weapon = ItemStack.EMPTY;
            for (int i = 0; i < p.getInventory().getContainerSize() && weapon.isEmpty(); i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (s.getItem() instanceof BowItem || s.getItem() instanceof CrossbowItem) weapon = s;
            }
        } else if (cat.equals("thrown") || cat.equals("fists")) weapon = ItemStack.EMPTY;
        String carrying = weapon.isEmpty() ? "" : "something wrapped in a cloth";
        Mystery m = open(level, v, p, Mystery.Kind.MURDER, dead.blockPosition(), dead, dead.displayNameCap(), carrying);
        m.intent = intent;
        m.cause = Bodies.wound(p, direct);
        m.method = "killed when they were alone";
        if (m.secret.isEmpty()) m.secret = cat.equals("fists") ? "bare hands" : "the " + categoryWords(cat).replaceFirst("^an? ", "");
        Bodies.expect(dead.getUUID(), m.cause, m.id);                        // the body that falls now is this case's
        weapon(level, m, p, weapon, cat);
        // Killed to silence a witness the watch had heard from: the watch knows the motive.
        for (Justice.JCase o : silenced) {
            boolean told = o.witnesses.stream().anyMatch(w -> w.id.equals(dead.getUUID()) && w.reported);
            if (!told) continue;
            m.motive = Mystery.Motive.GRUDGE;
            add(m, "note", dead.displayNameCap() + " had told the watch about " + m.truth.name() + "'s " + o.charge.word + " at " + o.place
                + ". Now they're dead.", List.of(Lead.named(p.getUUID(), m.truth.name())), true, null, null, "", "");
            break;
        }
        Scene.after(level, m);
        Breadcrumbs.trace(level, m, m.where, ClueBlock.Trace.BLOOD, Direction.NORTH, -1);
        m.watchNext = level.getGameTime() + Casework.pause(1200);              // found by somebody passing, in a while
        Detective.changed();
        return m;
    }

    /** An attack from behind that nobody else saw (Justice.harm): the victim glimpsed whoever it was as it turned. */
    @Nullable
    static Mystery assault(ServerLevel level, Villages.Village v, ServerPlayer p, VillageFolkEntity victim, float amount) {
        long[] last = RECENT.get(p.getUUID());
        if (last != null && level.getGameTime() - last[1] < 2400 && level.getGameTime() >= last[1]) {
            Mystery o = Detective.get((int) last[0]);
            if (o != null && o.kind == Mystery.Kind.ASSAULT && victim.getUUID().equals(o.victim) && o.status.current()) return o;   // the same attack
        }
        ItemStack held = p.getMainHandItem();
        String cat = category(held, null);
        Mystery m = open(level, v, p, Mystery.Kind.ASSAULT, victim.blockPosition(), victim, victim.displayNameCap(), "");
        m.cause = Bodies.wound(p, null);
        m.method = "struck from behind";
        int light = level.getMaxLocalRawBrightness(p.blockPosition());
        Recall rc = Recall.perceive(m.truth, new Recall.Seeing(Math.max(1.5, victim.distanceTo(p)), light, 0.5, false, true, false));
        if (rc != null) {
            m.sightings.add(new Mystery.Sighting(victim.getUUID(), victim.displayNameCap(), false, rc));
            List<Lead> leads = Lead.of(rc, m.truth);
            if (!leads.isEmpty()) add(m, "witness", victim.displayNameCap() + " only saw them as they turned: \"" + rc.describe(new Random(m.id)) + "\"",
                leads, false, null, victim.getUUID(), victim.displayNameCap(), "");
        }
        weapon(level, m, p, cat.equals("fists") || cat.equals("other") ? ItemStack.EMPTY : held, cat);
        if (m.secret.isEmpty()) m.secret = "a fist";
        Scene.after(level, m);
        Casework.report(level, v, m, victim.displayNameCap());               // it tells the watch at once
        return m;
    }

    /** Things taken from a folk's house or a shop with nobody to see (Justice.offence). */
    static Mystery theft(ServerLevel level, Villages.Village v, ServerPlayer p, String place, @Nullable Map<Item, Integer> took, BlockPos at) {
        boolean house = place.equals("a house");
        Mystery.Kind kind = house ? Mystery.Kind.BURGLARY : Mystery.Kind.SHOPLIFTING;
        String goods = words(took);
        long[] last = RECENT.get(p.getUUID());
        if (last != null && level.getGameTime() - last[1] < 2400 && level.getGameTime() >= last[1]) {
            Mystery o = Detective.get((int) last[0]);
            if (o != null && o.kind == kind && o.where.distSqr(at) <= 6 * 6 && o.status.current()) {   // the same chest, again
                if (took != null) mark(p, took, o.id);
                o.goods = o.goods.isEmpty() ? goods : o.goods + " and " + goods;
                RECENT.put(p.getUUID(), new long[]{ o.id, level.getGameTime() });
                Detective.changed();
                return o;
            }
        }
        VillageFolkEntity victim = null;
        String victimName = "";
        if (house) {
            Homes.Home h = Homes.homeAt(v.id(), at);
            if (h != null) for (UUID u : h.members) { VillageFolkEntity f = Civics.find(level, u); if (f != null && f.isAlive()) { victim = f; break; } }
        } else {
            for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, new net.minecraft.world.phys.AABB(at).inflate(20),
                    o -> o.stationTask() == AssistantEntity.StationTask.SHOP || o.stationTask() == AssistantEntity.StationTask.STORE)) { victim = o; break; }
        }
        if (victim != null) victimName = victim.displayNameCap();
        if (victimName.isEmpty()) victimName = house ? "a household" : place.replaceFirst("^the ", "");
        Mystery m = open(level, v, p, kind, at, victim, victimName, "a bundle");
        m.goods = goods;
        m.secret = "the " + goods.replaceFirst("^\\d+ ", "");
        m.method = house ? "took them from a chest in the house while nobody was in" : "lifted them while the counter was unwatched";
        if (took != null && !took.isEmpty()) {
            mark(p, took, m.id);
            add(m, "goods_person", Casework.cap(goods) + ", taken from " + (house ? victimName + "'s house" : place) + ", carried off by " + m.truth.name() + ".",
                List.of(Lead.named(p.getUUID(), m.truth.name())), true, null, null, "", "goods");
        }
        if (house) {
            BlockPos door = Scene.doorNear(level, at, 9);
            if (door != null) m.forced = door.immutable();                    // where it went in (nothing broken: it walked in)
        }
        Scene.after(level, m);
        m.watchNext = level.getGameTime() + Casework.pause(1600 + level.getRandom().nextInt(2400));
        Detective.changed();
        return m;
    }

    /** Damage to what the town built, nobody near enough to see (PlayerLaw.offence, Laws.offence, Justice.offence). */
    @Nullable
    static Mystery vandalism(ServerLevel level, Villages.Village v, ServerPlayer p, String what) {
        Object[] b = BROKE.remove(p.getUUID());
        BlockPos at = b == null ? p.blockPosition() : (BlockPos) b[0];
        BlockState st = b == null ? null : (BlockState) b[1];
        String thing = what.replaceFirst("^damaging ", "");
        long[] last = RECENT.get(p.getUUID());
        if (last != null && level.getGameTime() - last[1] < 2400 && level.getGameTime() >= last[1]) {
            Mystery o = Detective.get((int) last[0]);
            if (o != null && o.kind == Mystery.Kind.VANDALISM && o.where.distSqr(at) <= 24 * 24 && o.status.current()) {   // one spree, one case
                if (st != null) Scene.note(o, at, st, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                RECENT.put(p.getUUID(), new long[]{ o.id, level.getGameTime() });
                o.coins++;
                o.goods = "damage to " + thing + " (" + (o.coins + 1) + " places)";
                Detective.changed();
                return o;
            }
        }
        ItemStack held = p.getMainHandItem();
        String cat = category(held, null);
        Mystery m = open(level, v, p, Mystery.Kind.VANDALISM, at, null, thing.replaceFirst("^the ", "The "), "");
        m.goods = "damage to " + thing;
        m.secret = cat.equals("fists") ? "bare hands" : "the " + held.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
        m.method = "broke part of " + thing;
        if (st != null) {
            m.broke = NbtUtils.writeBlockState(st).toString();
            m.brokeAt = at.immutable();
            Scene.note(m, at, st, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());   // put back when the scene is cleaned
        }
        if (!cat.equals("fists") && !cat.equals("other")) {
            Set<UUID> who = carriers(level, m, cat);
            Mystery.Clue c = add(m, "marks", "Marks on what's left: " + categoryWords(cat) + " did that, not a stone.",
                List.of(Lead.motive(who, "carried " + categoryWords(cat))), false, null, null, "", "");
            BlockPos spot = at.relative(Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom()));
            if (!Breadcrumbs.trace(level, m, spot.above(), ClueBlock.Trace.SPLINTERS, Direction.NORTH, c.n)) Breadcrumbs.trace(level, m, at.above(2), ClueBlock.Trace.SPLINTERS, Direction.NORTH, c.n);
        }
        m.watchNext = level.getGameTime() + Casework.pause(600 + level.getRandom().nextInt(1000));
        Detective.changed();
        return m;
    }

    /** "3 bread and 2 apples". */
    static String words(@Nullable Map<Item, Integer> took) {
        if (took == null || took.isEmpty()) return "some things";
        List<String> w = new ArrayList<>();
        for (Map.Entry<Item, Integer> e : took.entrySet()) {
            String n = e.getKey().getDescription().getString().toLowerCase(java.util.Locale.ROOT);
            w.add(e.getValue() + " " + n + (e.getValue() > 1 && !n.endsWith("s") ? "s" : ""));
        }
        return String.join(" and ", w);
    }

    /** What it took, marked in its pack as the case's (as Justice marks the goods its own cases find). */
    static void mark(Player p, Map<Item, Integer> took, int caseId) {
        for (var e : took.entrySet()) {
            int left = e.getValue();
            for (int i = 0; i < p.getInventory().getContainerSize() && left > 0; i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (!s.is(e.getKey()) || Misdeeds.caseOf(s) != 0 || Justice.stolenCase(s) != 0) continue;
                ItemStack mk = s.getCount() > left ? s.split(left) : s;
                Misdeeds.mark(mk, caseId, "");
                if (mk != s && !p.getInventory().add(mk)) p.drop(mk, false);
                left -= mk.getCount();
            }
        }
        p.getInventory().setChanged();
    }

    // ------------------------------------------------------------------ the operator's stage

    /** The deed done for real by this player, as if nobody saw (Detective's "mystery by"). Returns what was done. */
    static String stage(ServerLevel level, Villages.Village v, ServerPlayer p, Mystery.Kind kind) {
        STAGED = p.getUUID();
        try {
            switch (kind) {
                case MURDER, ASSAULT -> {
                    VillageFolkEntity victim = null;
                    for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(24),
                            f -> f.isAlive() && !f.isBaby() && !f.isShowcase() && v.id().equals(f.ownerId()) && f.stationTask() != AssistantEntity.StationTask.GUARD)) {
                        if (victim == null || f.distanceToSqr(p) < victim.distanceToSqr(p)) victim = f;
                    }
                    if (victim == null) return "Nobody near enough to " + (kind == Mystery.Kind.MURDER ? "kill" : "strike") + ".";
                    if (kind == Mystery.Kind.MURDER) victim.hurt(level.damageSources().playerAttack(p), 1000.0F);
                    else victim.hurt(level.damageSources().playerAttack(p), Math.min(6.0F, Math.max(1.0F, victim.getHealth() - 2.0F)));
                }
                case BURGLARY, SHOPLIFTING -> {
                    BlockPos best = null;
                    for (BlockPos q : BlockPos.betweenClosed(p.blockPosition().offset(-8, -3, -8), p.blockPosition().offset(8, 4, 8))) {
                        if (!(level.getBlockEntity(q) instanceof net.minecraft.world.Container)) continue;
                        if (best == null || q.distSqr(p.blockPosition()) < best.distSqr(p.blockPosition())) best = q.immutable();
                    }
                    if (best == null || !(level.getBlockEntity(best) instanceof net.minecraft.world.Container c)) return "No chest near enough.";
                    ItemStack took = Misdeeds.lift(c, 16);
                    if (took.isEmpty()) return "Nothing worth taking in the chest at " + best.toShortString() + ".";
                    Map<Item, Integer> what = Map.of(took.getItem(), took.getCount());
                    if (!p.getInventory().add(took)) p.drop(took, false);
                    theft(level, v, p, kind == Mystery.Kind.BURGLARY ? "a house" : Justice.placeOf(level, v, best), what, best);
                }
                case VANDALISM -> {
                    BlockPos best = null;
                    for (BlockPos q : BlockPos.betweenClosed(p.blockPosition().offset(-8, -3, -8), p.blockPosition().offset(8, 5, 8))) {
                        if (!Mischief.breakable(level.getBlockState(q))) continue;
                        if (best == null || q.distSqr(p.blockPosition()) < best.distSqr(p.blockPosition())) best = q.immutable();
                    }
                    if (best == null) return "Nothing breakable near enough.";
                    BROKE.put(p.getUUID(), new Object[]{ best, level.getBlockState(best) });
                    String what = Laws.builtBy(level, v, best);
                    level.destroyBlock(best, false, p);
                    vandalism(level, v, p, "damaging " + (what == null ? "a window" : what));
                }
                default -> { return "Only murder, assault, burglary, shoplifting or vandalism by a player."; }
            }
        } finally {
            STAGED = null;
        }
        long[] last = RECENT.get(p.getUUID());
        Mystery m = last == null ? null : Detective.get((int) last[0]);
        return m == null ? "Done, but no case opened (somebody saw it, or the law is off)." : "DETECTIVE case " + m.id + ": " + m.title() + " by "
            + p.getName().getString() + " (" + m.clues.size() + " clues so far, " + m.suspects.size() + " suspects).";
    }

    // ------------------------------------------------------------------ the steps after, and anything dropped

    static final String[] PRINTS_WAY = {
        "Boot prints, {size}, leading off to the {dir}.",
        "A line of boot prints, {size}, going {dir}. In no great hurry, by the spacing.",
        "Boot prints, {size}, off to the {dir}. Whoever it was didn't stop to look back.",
        "Prints in the ground, {size}, heading {dir}.",
        "A trail of boot prints, {size}, away to the {dir}.",
        "Boot prints, {size}, walking off {dir} as if they'd every right to.",
    };

    /** The player's steps since the deed: prints along them (none in the rain, none on stone), blood with them for a killing. */
    static void walked(ServerLevel level, Mystery m, List<BlockPos> steps) {
        if (steps.isEmpty() || !m.status.current() || m.truth == null) return;
        BlockPos end = steps.get(steps.size() - 1);
        double far = Math.sqrt(m.where.distSqr(end));
        String dir = far >= 3 ? Lead.compass(Lead.headingOf(m.where.getX(), m.where.getZ(), end.getX(), end.getZ())) : "";
        int b = m.truth.boot();
        boolean night = Math.floorMod(level.getDayTime(), 24000L) >= 13000;
        boolean blur = night || (m.id & 3) == 0;
        Lead boot = blur ? Lead.boot(Math.max(4, b - 1), Math.min(10, b + 1)) : Lead.boot(b, b);
        List<Lead> leads = new ArrayList<>(List.of(boot));
        if (!dir.isEmpty()) leads.add(Lead.heading(m.where.getX(), m.where.getZ(), Lead.headingOf(m.where.getX(), m.where.getZ(), end.getX(), end.getZ()),
            "off to the " + dir));
        boolean rain = level.isRaining() && level.canSeeSky(m.where);
        if (!rain) {
            int n = m.clues.size() + 1;
            List<BlockPos> laid = new ArrayList<>();
            BlockPos lastLaid = null;
            for (BlockPos s : steps) {
                if (laid.size() >= 14) break;
                if (lastLaid != null && lastLaid.distSqr(s) < 4) continue;
                Direction face = lastLaid == null ? Direction.NORTH : Direction.fromYRot(Lead.headingOf(lastLaid.getX(), lastLaid.getZ(), s.getX(), s.getZ()));
                BlockPos at = Breadcrumbs.traceAt(level, m, s.above(), ClueBlock.Trace.FOOTPRINT, face, n);
                if (at != null) laid.add(at);
                lastLaid = s;
            }
            if (!laid.isEmpty()) {
                String size = blur ? "about a size " + b + ", give or take" : "a size " + b;
                String text = dir.isEmpty() ? "Boot prints, " + size + ", milling about the spot. Whoever it was stood about a while."
                    : Lines.fill(Lines.pick(new Random(m.id), PRINTS_WAY), "size", size, "dir", dir);
                add(m, "footprints", text, leads, false, laid.get(0), null, "", "cast");
            }
        }
        if (m.kind.violent() && !dir.isEmpty()) {
            int n = m.clues.size() + 1;
            boolean any = false;
            for (int i = 1; i < Math.min(steps.size(), 5); i++) any |= Breadcrumbs.trace(level, m, steps.get(i).above(), ClueBlock.Trace.BLOOD, Direction.NORTH, n);
            if (any) {
                List<Lead> bl = new ArrayList<>(leads.subList(leads.size() - 1, leads.size()));
                if (m.truth.limp()) bl.add(Lead.limp());
                add(m, "blood", "Drops of blood leading off to the " + dir + (m.truth.limp() ? ". Whoever it was was hurt themselves." : "."), bl, false,
                    steps.get(1), null, "", "blood");
            }
        }
        for (Mystery.Sighting s : m.sightings) if (s.recall.fled.isEmpty() && !dir.isEmpty()) s.recall.fled = "to the " + dir;
        Detective.changed();
        CrimeBoard.refresh(m.village);
    }

    @SubscribeEvent
    public static void onToss(ItemTossEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level)) return;
        PlayerTrail.Walk w = PlayerTrail.WALKS.get(p.getUUID());
        if (w == null) return;
        com.jrpetty.mcassistant.Guard.run("a thing dropped at a scene", () -> dropped(level, p, w.caseId, e.getEntity().getItem()));
    }

    /** Something the culprit dropped near the scene, in the moments after: a clue that points at the players about. */
    static void dropped(ServerLevel level, ServerPlayer p, int caseId, ItemStack s) {
        Mystery m = Detective.get(caseId);
        if (m == null || s.isEmpty() || p.blockPosition().distSqr(m.where) > 16 * 16) return;
        for (Mystery.Clue c : m.clues) if (c.kind.equals("dropped")) return;
        Set<UUID> players = new LinkedHashSet<>(m.players);
        String what = s.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
        Mystery.Clue c = add(m, "dropped", Casework.cap(s.getCount() > 1 ? s.getCount() + " " + what : "a " + what) + ", dropped near " + m.place
            + ". Not the sort of thing folk leave lying about.", List.of(Lead.motive(players, "one of the players in town")), false, p.blockPosition(), null, "", "goods");
        Breadcrumbs.trace(level, m, p.blockPosition().above(), ClueBlock.Trace.TOOL, Direction.NORTH, c.n);
        Detective.changed();
    }
}
