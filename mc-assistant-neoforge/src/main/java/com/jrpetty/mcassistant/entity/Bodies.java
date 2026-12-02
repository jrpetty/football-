package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.DetectiveConfig;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.item.DetectiveItems;
import com.jrpetty.mcassistant.item.EvidenceBagItem;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [detective] Bodies: every death leaves one (folk, players, soldiers; other creatures if the config says so), lying
 * where it fell, settled on the ground. Right-click to examine: who it was, the cause and the wounds, how long since,
 * and what it had on it (bagged as evidence when it is a case's). It goes when it is buried (the funeral the morning
 * after a folk dies), when the undertaker is called, or after the config's while, unattended; never while it is still
 * the evidence of a case the coroner hasn't seen. A player's body may hold its things for it to take back (the config's
 * playerBodyHoldsItems; never with keepInventory). Capped in number (the oldest goes first), and soldiers' bodies
 * separately, so a battle cannot fill the world.
 *
 * <p><b>The API</b> for other systems (a battle, a disaster): {@link #spawn(ServerLevel, LivingEntity, String, boolean)}
 * lays the body of any living thing with a cause in words; {@link #bury} takes one away with a word of how.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Bodies {

    private Bodies() {}

    /** A cause and a case to give the next body of this entity (the deed sets it just before the blow). */
    static final Map<UUID, Object[]> PENDING = new ConcurrentHashMap<>();
    /** A player's latest body, for its drops. */
    private static final Map<UUID, UUID> PLAYER_BODY = new ConcurrentHashMap<>();

    /** The cause and case for the next death of this entity. */
    static void expect(UUID who, String cause, int caseId) {
        PENDING.put(who, new Object[]{ cause, caseId });
    }

    // ------------------------------------------------------------------ the API

    /** Lay the body of anything that died, with a cause in words ("an arrow in the chest", "a bad fall"). */
    @Nullable
    public static BodyEntity spawn(ServerLevel level, LivingEntity dead, String cause) {
        return spawn(level, dead, cause, false);
    }

    /** As above; {@code soldier} counts it against the battlefield's own cap. */
    @Nullable
    public static BodyEntity spawn(ServerLevel level, LivingEntity dead, String cause, boolean soldier) {
        if (!DetectiveConfig.bodies()) return null;
        BodyEntity b = DetectiveItems.BODY.get().create(level);
        if (b == null) return null;
        String kind = dead instanceof Player ? "player" : soldier ? "soldier" : dead instanceof VillageFolkEntity ? "folk" : "mob";
        CompoundTag t = new CompoundTag();
        String name = dead instanceof VillageFolkEntity f ? f.displayNameCap() : dead instanceof Player p ? p.getGameProfile().getName()
            : dead.getDisplayName().getString();
        t.putString("name", name);
        t.putUUID("who", dead.getUUID());
        t.putString("kind", kind);
        t.putString("type", BuiltInRegistries.ENTITY_TYPE.getKey(dead.getType()).toString());
        t.putString("cause", cause);
        t.putLong("died", level.getDayTime());
        t.putInt("pose", dead.getRandom().nextInt(10) < 6 ? 0 : 1);
        t.putBoolean("baby", dead.isBaby());
        if (dead instanceof VillageFolkEntity f) {
            t.putLong("look", f.clientLook());
            t.putInt("marks", f.clientMarks());
            t.putInt("age", f.ageYears());
            t.putString("trade", f.stationTask().title);
            t.putInt("purse", f.purse());
        }
        if (!(dead instanceof Player)) {
            byte[] data = looks(level, dead);
            if (data.length > 0 && data.length < 8000) t.putByteArray("data", data);
        }
        ListTag gear = new ListTag();
        for (EquipmentSlot slot : new EquipmentSlot[]{ EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET }) {
            ItemStack s = dead.getItemBySlot(slot);
            if (s.isEmpty()) continue;
            CompoundTag g = new CompoundTag();
            g.putString("slot", slot.getName());
            g.put("stack", s.copyWithCount(1).save(level.registryAccess()));
            gear.add(g);
        }
        t.put("gear", gear);
        Object[] pend = PENDING.remove(dead.getUUID());
        if (pend != null) {
            t.putString("cause", (String) pend[0]);
            b.caseId = (Integer) pend[1];
        }
        b.setInfo(t);
        b.moveTo(dead.getX(), dead.getY() + 0.05, dead.getZ(), dead.getYRot() + (dead.getRandom().nextFloat() - 0.5F) * 40F, 0F);
        b.born = level.getGameTime();
        level.addFreshEntity(b);
        if (dead instanceof Player) PLAYER_BODY.put(dead.getUUID(), b.getUUID());
        cap(level, soldier);
        if (b.caseId > 0) {
            Mystery m = Detective.get(b.caseId);
            if (m != null) {
                m.body = b.getUUID();
                Detective.changed();
            }
        }
        return b;
    }

    /** Take a body away: buried, or to the undertaker's. */
    public static void bury(BodyEntity b, String how) {
        if (b.isRemoved()) return;
        if (b.level() instanceof ServerLevel level) {
            // A player's things are not lost with it: they fall where it lay.
            for (int i = 0; i < b.items.getContainerSize(); i++) {
                ItemStack s = b.items.removeItemNoUpdate(i);
                if (!s.isEmpty()) level.addFreshEntity(new ItemEntity(level, b.getX(), b.getY() + 0.3, b.getZ(), s));
            }
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, b.getX(), b.getY() + 0.3, b.getZ(), 6, 0.4, 0.1, 0.4, 0.01);
        }
        b.discard();
    }

    /** The bodies near a place. */
    public static List<BodyEntity> near(ServerLevel level, BlockPos at, double r) {
        return level.getEntitiesOfClass(BodyEntity.class, new AABB(at).inflate(r));
    }

    /** The dead's own synced looks (its face, its clothes, its trade), as bytes for the client to dress a likeness in. */
    static byte[] looks(ServerLevel level, LivingEntity dead) {
        try {
            List<SynchedEntityData.DataValue<?>> vals = dead.getEntityData().getNonDefaultValues();
            if (vals == null) return new byte[0];
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            for (SynchedEntityData.DataValue<?> v : vals) v.write(buf);
            buf.writeByte(255);
            byte[] out = new byte[buf.readableBytes()];
            buf.readBytes(out);
            buf.release();
            return out;
        } catch (RuntimeException e) {
            return new byte[0];
        }
    }

    /** Over the cap: the oldest of its kind goes first (an unexamined case's last of all). */
    static void cap(ServerLevel level, boolean soldier) {
        List<BodyEntity> all = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e instanceof BodyEntity b && !b.isRemoved()) all.add(b);
        int max = DetectiveConfig.maxBodies(), battle = DetectiveConfig.maxBattlefield();
        all.sort(Comparator.comparingLong((BodyEntity b) -> evidence(b) ? 1 : 0).thenComparingLong(b -> b.born));
        int soldiers = 0;
        for (BodyEntity b : all) if ("soldier".equals(b.kind())) soldiers++;
        int over = all.size() - max;
        for (BodyEntity b : all) {
            if (soldier && soldiers > battle && "soldier".equals(b.kind())) {
                bury(b, "taken from the field");
                soldiers--;
                over--;
                continue;
            }
            if (over > 0 && !evidence(b)) {
                bury(b, "taken away");
                over--;
            }
        }
    }

    /** Still the evidence of an open case the coroner hasn't seen. */
    static boolean evidence(BodyEntity b) {
        if (b.caseId <= 0) return false;
        Mystery m = Detective.get(b.caseId);
        return m != null && m.status.current() && !m.coronerDone;
    }

    // ------------------------------------------------------------------ deaths

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent e) {
        if (e.isCanceled() || !(e.getEntity().level() instanceof ServerLevel level) || !DetectiveConfig.bodies()) return;
        LivingEntity dead = e.getEntity();
        if (dead instanceof BodyEntityHost) return;
        boolean folk = dead instanceof VillageFolkEntity;
        if (folk && ((VillageFolkEntity) dead).isShowcase()) return;
        boolean soldier = folk && dead.getTags().contains("mca_soldier");
        if (dead instanceof Player ? !DetectiveConfig.bodiesPlayers() : soldier ? !DetectiveConfig.bodiesSoldiers()
            : folk ? !DetectiveConfig.bodiesFolk() : !DetectiveConfig.bodiesMobs() || !(dead instanceof net.minecraft.world.entity.Mob)) return;
        com.jrpetty.mcassistant.Guard.run("a body laid", () -> {
            BodyEntity b = spawn(level, dead, causeOf(dead, e.getSource()), soldier);
            if (b != null && !(dead instanceof Player)) dead.setInvisible(true);   // the body takes its place; no second one falling
        });
    }

    /** Marker for anything that must never leave a body (none yet; for other systems' stand-ins). */
    public interface BodyEntityHost {}

    /** A player's drops into its body, when the config says so and keepInventory is off. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDrops(LivingDropsEvent e) {
        if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer p) || !DetectiveConfig.playerBodyItems()) return;
        if (p.serverLevel().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;
        UUID id = PLAYER_BODY.remove(p.getUUID());
        if (id == null || !(p.serverLevel().getEntity(id) instanceof BodyEntity b)) return;
        int slot = 0;
        for (ItemEntity it : e.getDrops()) {
            if (slot >= b.items.getContainerSize()) break;
            b.items.setItem(slot++, it.getItem().copy());
        }
        e.setCanceled(true);
    }

    /** What killed it, in words. */
    static String causeOf(LivingEntity dead, DamageSource s) {
        String id = s.getMsgId();
        Entity by = s.getEntity();
        if (dead instanceof VillageFolkEntity f && ("genericKill".equals(id) || "outOfWorld".equals(id) && by == null) && f.isOld()) return "old age; died peacefully";
        // [crimefix] A person's hand: the wound, never the name (who did it is the case's to find, not the body's to say).
        if (by instanceof Player && by != dead || by instanceof VillageFolkEntity) return wound((LivingEntity) by, s.getDirectEntity());
        if (by != null) return "attacked by " + by.getDisplayName().getString().toLowerCase(java.util.Locale.ROOT);
        return switch (id) {
            case "fall" -> "a bad fall";
            case "drown" -> "drowning";
            case "inFire", "onFire", "lava", "hotFloor" -> "burns";
            case "starve" -> "hunger";
            case "freeze" -> "the cold";
            case "lightningBolt" -> "a lightning strike";
            case "explosion", "explosion.player" -> "an explosion";
            case "cactus", "sweetBerryBush" -> "a hundred small cuts";
            case "inWall", "cramming" -> "crushed";
            default -> "unknown causes";
        };
    }

    /** The wound a person's attack leaves, by what it was done with. */
    static String wound(LivingEntity by, @Nullable Entity direct) {
        if (direct instanceof net.minecraft.world.entity.projectile.AbstractArrow) return "an arrow wound";
        if (direct instanceof net.minecraft.world.entity.projectile.Projectile) return "a blow from something thrown";
        ItemStack held = by.getMainHandItem();
        net.minecraft.world.item.Item it = held.getItem();
        if (it instanceof net.minecraft.world.item.SwordItem) return "a deep cut from a blade";
        if (it instanceof net.minecraft.world.item.AxeItem) return "a heavy blow from an axe (blunt and cutting)";
        if (it instanceof net.minecraft.world.item.TridentItem) return "a stab wound from a pronged blade";
        if (it instanceof net.minecraft.world.item.DiggerItem) return "a heavy blow to the head (blunt)";
        if (held.isEmpty()) return "a beating: bruising and cuts, as from a fight";
        return "a heavy blow (blunt)";
    }

    // ------------------------------------------------------------------ its keeping

    /** Every two seconds per body: the funeral, the undertaker, or the while it waits. */
    static void tick(ServerLevel level, BodyEntity b) {
        if (b.born == BodyEntity.UNSET) return;
        long age = level.getGameTime() - b.born;
        long wait = (long) (DetectiveConfig.bodyMinutes() * 1200);
        // Its owner's things: longer to come back for them, but never past the hour.
        if ("player".equals(b.kind()) && b.holdsItems()) wait = Math.min(wait * 4, (long) (DetectiveConfig.MOST_PLAYER_BODY_MINUTES * 1200));
        if (age > wait) {
            // [crimescene] Every body goes in the end. One the coroner hasn't seen: the coroner's word goes in the file first,
            // so the case can still be worked.
            if (evidence(b)) {
                Mystery m = Detective.get(b.caseId);
                Casework.coroner(level, m, b, null);
                Detective.note(m, null, com.jrpetty.mcassistant.detective.Lines.fill(com.jrpetty.mcassistant.detective.Lines.pick(
                    new java.util.Random(b.caseId * 31L + age), com.jrpetty.mcassistant.detective.Lines.UNDERTAKER), "name", b.deadName()), true);
            }
            bury(b, "taken away");
            return;
        }
        if (evidence(b)) return;                                        // the coroner first, then the funeral
        // A folk's body: buried at its funeral, the morning after.
        if ("folk".equals(b.kind())) {
            long died = b.died(), now = level.getDayTime();
            if (now / 24000L > died / 24000L && Math.floorMod(now, 24000L) >= Church.FUNERAL_FROM + 1500) {
                Mystery m = b.caseId > 0 ? Detective.get(b.caseId) : null;
                if (m != null) Detective.note(m, null, b.deadName() + " was laid to rest. The town turned out.", true);
                bury(b, "buried");
            }
        }
    }

    // ------------------------------------------------------------------ examining

    static void examine(ServerPlayer p, BodyEntity b) {
        PlayerLife.open(p, "body", LifePage.args("id", b.getId()));
    }

    /** "about three hours", "since yesterday". */
    static String since(long died, long now) {
        long t = Math.max(0, now - died), hours = t / 1000;
        if (t < 600) return "minutes ago; still warm";
        if (hours < 2) return "about an hour";
        if (hours < 24) return "about " + hours + " hours";
        long days = hours / 24;
        return days == 1 ? "since yesterday" : days + " days";
    }

    /** The wounds, from the cause, as a healer would put them. Kept plain. */
    static String wounds(String cause) {
        String c = cause.toLowerCase(java.util.Locale.ROOT);
        if (c.contains("old age")) return "None. Peaceful, by the look of it.";
        if (c.contains("small cuts")) return "A hundred small scratches. Thorns, or a cactus.";
        if (c.contains("stab")) return "A single deep wound to the side. Quick, at least.";
        if (c.contains("blade") || c.contains("cut from")) return "A deep cut. A blade did that.";
        if (c.contains("beating") || c.contains("fight")) return "Bruising and cuts, as from a fight.";
        if (c.contains("blow") || c.contains("blunt")) return "A heavy blow to the back of the head.";
        if (c.contains("poison")) return "No wound. A bitter smell at the lips, and the colour's wrong.";
        if (c.contains("arrow")) return "An arrow wound.";
        if (c.contains("fall")) return "Broken bones, as from a fall.";
        if (c.contains("drown")) return "Water in the lungs.";
        if (c.contains("burn")) return "Burns.";
        if (c.contains("struck") || c.contains("attacked")) return "Bruising and cuts, as from a fight.";
        return "Nothing a healer can name for certain.";
    }

    /** The body's page (PlayerLife "body"). */
    static final class Page implements PlayerLife.Page {
        @Override
        public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
            Entity e = p.serverLevel().getEntity(c.args.getInt("id"));
            if (!(e instanceof BodyEntity b) || b.isRemoved()) {
                LifePage page = new LifePage("body", "Nobody here", "The body has been taken away.", p.registryAccess());
                page.text("It has been buried or taken to the undertaker's.", 4);
                return page;
            }
            CompoundTag info = b.info();
            String name = b.deadName();
            String kind = b.kind();
            long now = p.serverLevel().getDayTime();
            Mystery m = b.caseId > 0 ? Detective.get(b.caseId) : null;
            LifePage page = new LifePage("body", name, "player".equals(kind) ? "A player" : "soldier".equals(kind) ? "A soldier"
                : info.contains("trade") ? info.getInt("age") + " years, " + info.getString("trade") : "Dead", p.registryAccess());
            LifePage.Row r = page.row(null, name, "Dead " + since(b.died(), now) + ".", "");
            UUID who = b.who();
            if (who != null) {
                r.face(who, -1, "player".equals(kind), name);
                if (info.contains("look")) {
                    // Painted from its look: the folk will not be in sight again.
                    r.x.getCompound("face").putLong("look", info.getLong("look"));
                    r.x.getCompound("face").putInt("marks", info.getInt("marks"));
                }
            }
            page.heading("The body");
            boolean coroner = m == null || m.coronerDone;
            String cause = b.cause().startsWith("struck down by") ? "a violent death: bruising and cuts, as from a fight" : b.cause();   // [crimefix] an old body's name
            page.box("Cause of death", List.of(coroner || !"folk".equals(kind) ? cap(cause) : "For the coroner to say. (A healer can tell you.)",
                "Wounds: " + (coroner ? wounds(cause) : "not yet examined"), "Time since death: " + since(b.died(), now)), 0xFF7A2E2E);
            if (m != null) {
                page.heading("The case");
                page.text("Case " + m.id + ": " + m.title() + ". " + m.status.words + ".", 0);
                if (!m.coroner.isEmpty()) page.text("Coroner: " + m.coroner, 0);
                LifePage.Row br = page.buttons();
                br.button("Open the crime board", "board", LifePage.args("case", m.id)).primary();
                if (!coroner) br.button("Examine the wounds yourself", "coroner", LifePage.args("id", b.getId()));
                if (info.getInt("purse") > 0 && !info.getBoolean("bagged")) br.button("Bag the belongings as evidence", "bag", LifePage.args("id", b.getId()));
            }
            if ("player".equals(kind)) {
                page.heading("Belongings");
                if (b.holdsItems()) {
                    int n = 0;
                    for (int i = 0; i < b.items.getContainerSize(); i++) if (!b.items.getItem(i).isEmpty()) n++;
                    page.text(n + (n == 1 ? " stack" : " stacks") + " of things lie with the body.", 0);
                    if (p.getUUID().equals(who)) page.buttons().button("Take back your things", "take", LifePage.args("id", b.getId())).primary();
                    else page.text("Only its owner can take them back.", 4);
                } else page.text("Nothing on it.", 4);
            } else if (info.getInt("purse") > 0) {
                page.heading("Belongings");
                page.text(info.getBoolean("bagged") ? "Bagged as evidence." : "A purse with " + info.getInt("purse") + " coins, and the clothes on its back.", 0);
            }
            if (m == null || !m.status.current()) {
                page.buttons().button("Send for the undertaker", "undertaker", LifePage.args("id", b.getId()));
            }
            return page;
        }

        @Override
        @Nullable
        public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
            Entity e = p.serverLevel().getEntity(args.getInt("id"));
            BodyEntity b = e instanceof BodyEntity x && !x.isRemoved() ? x : null;
            switch (action) {
                case "board" -> {
                    CrimeBoard.open(p, p.blockPosition(), args.getInt("case"));
                    return "#open:";
                }
                case "take" -> {
                    if (b == null || !p.getUUID().equals(b.who())) return "!That isn't yours to take.";
                    for (int i = 0; i < b.items.getContainerSize(); i++) {
                        ItemStack s = b.items.removeItemNoUpdate(i);
                        if (!s.isEmpty() && !p.getInventory().add(s)) p.drop(s, false);
                    }
                    return "Your things, back where they belong.";
                }
                case "undertaker" -> {
                    if (b == null) return "!It's already gone.";
                    if (evidence(b)) return "!Not while the case needs it.";
                    bury(b, "the undertaker");
                    return "The undertaker comes with a cart and a sheet, and takes " + b.deadName() + " away with care.";
                }
                case "coroner" -> {
                    if (b == null) return "!It's already gone.";
                    Mystery m = b.caseId > 0 ? Detective.get(b.caseId) : null;
                    if (m == null) return null;
                    Casework.coroner(p.serverLevel(), m, b, p);
                    return "You look closely. " + m.coroner;
                }
                case "bag" -> {
                    if (b == null) return "!It's already gone.";
                    Mystery m = b.caseId > 0 ? Detective.get(b.caseId) : null;
                    if (m == null) return null;
                    CompoundTag t = b.info().copy();
                    t.putBoolean("bagged", true);
                    b.setInfo(t);
                    ItemStack bag = EvidenceBagItem.sealed(DetectiveItems.EVIDENCE_BAG.get(), m.id, -1, "goods", b.deadName() + "'s purse ("
                        + t.getInt("purse") + " coins)", Justice.placeOf(p.serverLevel(), Villages.get(m.village), b.blockPosition()), p.getName().getString(),
                        Detective.when(p.serverLevel().getDayTime()));
                    if (!p.getInventory().add(bag)) p.drop(bag, false);
                    m.evidence.add("goods|" + b.deadName() + "'s purse|" + "on the body|" + p.getName().getString() + "|" + Detective.when(p.serverLevel().getDayTime()));
                    Detective.note(m, p, "Bagged " + b.deadName() + "'s purse from the body: " + t.getInt("purse") + " coins still in it.", false);
                    return "Bagged and tagged.";
                }
                default -> { return null; }
            }
        }

    }

    static String cap(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ for the tests

    public static BodyEntity spawnForTests(ServerLevel level, LivingEntity dead, String cause) { return spawn(level, dead, cause, false); }

    public static void tickForTests(ServerLevel level, BodyEntity b) { tick(level, b); }

    public static int caseForTests(BodyEntity b) { return b.caseId; }

    public static long ageOfForTests(ServerLevel level, BodyEntity b) { return b.born == BodyEntity.UNSET ? -1 : level.getGameTime() - b.born; }

    /** [crimescene] A body made older by so many ticks, as if it had lain there that long. */
    public static void ageForTests(ServerLevel level, BodyEntity b, long ticks) {
        if (b.born == BodyEntity.UNSET) b.born = level.getGameTime();
        b.born -= ticks;
    }

    public static String causeForTests(BodyEntity b) { return b.cause(); }
}
