package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.Guard;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.item.HarbourItems;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [harbour] The towns' ships: every ship built at a town's yard, where she is and what she is doing, kept in the world's
 * books (a ship outlasts a restart wherever she was).
 *
 * <ul>
 * <li><b>Moored</b> at a berth (Port) she is her blocks: walk her decks, go below, open her hold. Her crew keep her (ShipCrew):
 *     the captain on the quarterdeck, the cook in the galley, the hands about the deck. Her starboard anchor lies on the bottom
 *     at the end of its cable, her gangplank is down to the wharf, and the dockers work her cargo with the crane (Docks).</li>
 * <li><b>Casting off</b>: the gangplank comes up, the anchor is weighed link by link, and she is taken up into a ship under
 *     sail (ShipEntity), everybody on her deck aboard where they stand. She is warped out stern first by her boats till she
 *     has sea room, comes round, sets her canvas, fills and stands out to sea down the lane.</li>
 * <li><b>At sea</b>: out of sight of land (nobody near her) she is kept in the books, the days of her passage counted from the
 *     distance and her kind's speed; a storm at her port of call holds her off, a calm slows her. Now and then (rarely, more
 *     so for a ship in poor repair) one is lost: her cargo is gone (paid for if she was insured), and some of it comes ashore
 *     as salvage. A player aboard sails with her: the passage passes in a blink of darkness and he is off the other port with
 *     her.</li>
 * <li><b>Coming in</b>: sighted off the port she stands in under full sail, takes in her canvas, glides up to her berth and
 *     is made fast: set down as blocks again, her anchor let go, her gangplank lowered, her dues and the customs paid (the
 *     town's market toll on the worth of what she lands: TaxBook).</li>
 * </ul>
 *
 * <p>Ship movement can be switched off (HarbourConfig): ships then never leave their berths as moving ships; their voyages
 * are kept in the books alone and they are simply at their next port when they get there.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Ships {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private Ships() {}

    public enum State { YARD, MOORED, CASTING_OFF, OUTBOUND, AT_SEA, INBOUND, WRECKED }

    /** One lot of cargo aboard: whose (a shipment, or her own trade), what, where it goes, and whether it is in her hold yet. */
    public static final class Lot {
        public String shipment = "";
        public ItemStack stack = ItemStack.EMPTY;
        @Nullable public UUID to;
        public boolean aboard;
        public int value;
        /** [harbour] The port she took it on at, and what she paid for it there (her own trade's lots). */
        @Nullable public UUID from;
        public int cost;
        /**
         * [harbour] Where the lot is in its handling: on her manifest still in the stores (or the warehouse), in a docker's
         * hands on the way aboard, waiting on the wharf under the crane to go aboard, aboard; and landing: hoisted out onto the
         * wharf, in a docker's hands on the way up to the warehouse. The goods in hand or on the wharf are the lot's stack
         * itself (out of the stores or her hold, not yet into the other), so nothing is in two places and nothing is lost.
         */
        public static final int PLANNED = 0, CARRIED_ABOARD = 1, ON_WHARF_IN = 2, ABOARD = 3, ON_WHARF_OUT = 4, CARRIED_ASHORE = 5;
        public int stage = ABOARD;
        /** Which of the dockers has it (-1 none); how many her manifest asked for; set down in the warehouse for her already. */
        public int gang = -1, want;
        public boolean staged;
        /**
         * [harbour5] A deal's lot still in its sender's stores, reserved for her (Shipments.dispatch by sea): it leaves the stores
         * only when a docker or the crane lifts it (Docks.pickUp), and till then the town can neither spend nor sell it
         * (Voyages.reserved). A lot of an older save has the goods in hand already (false).
         */
        public boolean reserved;

        CompoundTag save(HolderLookup.Provider reg) {
            CompoundTag t = new CompoundTag();
            t.putString("s", shipment);
            if (!stack.isEmpty()) t.put("i", stack.save(reg));
            if (to != null) t.putUUID("to", to);
            t.putBoolean("a", aboard);
            t.putInt("v", value);
            if (from != null) t.putUUID("fr", from);
            t.putInt("c", cost);
            t.putInt("st", stage);
            t.putInt("g", gang);
            t.putInt("w", want);
            t.putBoolean("sg", staged);
            if (reserved) t.putBoolean("rs", true);
            return t;
        }

        static Lot load(CompoundTag t, HolderLookup.Provider reg) {
            Lot l = new Lot();
            l.shipment = t.getString("s");
            l.stack = t.contains("i") ? ItemStack.parseOptional(reg, t.getCompound("i")) : ItemStack.EMPTY;
            if (t.hasUUID("to")) l.to = t.getUUID("to");
            l.aboard = t.getBoolean("a");
            l.value = t.getInt("v");
            if (t.hasUUID("fr")) l.from = t.getUUID("fr");
            l.cost = t.getInt("c");
            l.stage = t.contains("st") ? t.getInt("st") : l.aboard ? ABOARD : PLANNED;
            l.gang = t.contains("g") ? t.getInt("g") : -1;
            l.want = t.contains("w") ? t.getInt("w") : l.stack.getCount();
            l.staged = t.getBoolean("sg");
            l.reserved = t.getBoolean("rs");
            return l;
        }
    }

    /** One ship. */
    public static final class Ship {
        public UUID id = UUID.randomUUID();
        public String name = "";
        public ShipClass kind = ShipClass.BRIG;
        public DyeColor colour = DyeColor.WHITE;
        public UUID home;
        @Nullable public UUID owner;
        public String ownerName = "";
        public final Map<UUID, Integer> shares = new LinkedHashMap<>();
        public int condition = 100;
        public State state = State.YARD;
        /** The port she lies at (or is bound for), her berth there, her block origin and heading, the water's level. */
        @Nullable public UUID port;
        public int berth;
        public BlockPos origin = BlockPos.ZERO;
        public Direction bow = Direction.NORTH;
        public int surface;
        /** What was in her hold while she is not blocks (by her block's place). */
        public final Map<Long, CompoundTag> stowed = new HashMap<>();
        @Nullable public UUID entity;
        @Nullable public UUID dest;
        public long departAt, arriveAt;
        public final List<Lot> cargo = new ArrayList<>();
        public final Map<UUID, UUID> passengers = new LinkedHashMap<>();
        public final List<UUID> crew = new ArrayList<>();
        public final List<String> log = new ArrayList<>();
        public int yard, voyages, earned;
        /** [harbour5] Her pieces paid for at the yard while her town slept (HarbourBooks): the slip's steps up to here are hers to set
         *  up out of the works' account when its ground is back, a few at a time by the shipwright where anybody sees. */
        public int booked;
        public boolean insured;
        /** A turn round the bay (her owner at the helm), home to the same berth. */
        public boolean cruise;
        /** The anchor's cable let down (blocks), and the step of casting off (0 nothing yet). */
        public int cable, castStep;
        public long launchedDay = -1;
        /**
         * [harbour] In port in the books: she lies at {@code port} (a port nobody is near, its ground asleep), her cargo
         * worked out of and into her hold as it is kept in the books ({@code stowed}), till she sails again.
         */
        public boolean calling;
        /** The port she last sailed from; what she last landed and took on, in a few words (the Harbour page). */
        @Nullable public UUID from;
        public String lastIn = "", lastOut = "";
        /** A fresh call: what she takes on next starts a new "last took on"; the lots there were to land when she came in. */
        public transient boolean outCall;
        public int landTotal;
        /** The places the sea is kept out of her under way (Bilge), given back when she is done with them. */
        public final java.util.Set<Long> bilge = new java.util.LinkedHashSet<>();

        /** [harbour] What her people have fitted aboard her (blocks set by her frame's place), and fittings taken off. */
        public final Map<Long, net.minecraft.world.level.block.state.BlockState> built = new LinkedHashMap<>();
        public final java.util.Set<Long> unbuilt = new java.util.LinkedHashSet<>();
        /** Bumped at every change of her fitting (the plan's cache, her ship under sail's copy). */
        public int fitting;
        private ShipDesign.Plan fittedPlan;
        private int fittedAt = -1;

        public ShipDesign.Plan plan() {
            ShipDesign.Plan base = ShipDesign.of(kind, colour);
            if (built.isEmpty() && unbuilt.isEmpty()) return base;
            if (fittedPlan == null || fittedAt != fitting) {
                fittedPlan = ShipDesign.fitted(base, built, unbuilt);
                fittedAt = fitting;
            }
            return fittedPlan;
        }

        /** Her fitting as the ship under sail carries it to the clients. */
        public CompoundTag fittingTag() {
            CompoundTag t = new CompoundTag();
            t.putInt("v", fitting);
            CompoundTag b = new CompoundTag();
            built.forEach((k, st) -> b.put(Long.toString(k), net.minecraft.nbt.NbtUtils.writeBlockState(st)));
            t.put("set", b);
            t.putLongArray("off", unbuilt.stream().mapToLong(Long::longValue).toArray());
            return t;
        }

        public String title() {
            return name + ", " + kind.article;
        }

        public boolean blocks() {
            return state == State.MOORED || state == State.YARD || state == State.CASTING_OFF;
        }

        CompoundTag save(HolderLookup.Provider reg) {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putString("name", name);
            t.putString("kind", kind.name());
            t.putInt("colour", colour.getId());
            if (home != null) t.putUUID("home", home);
            if (owner != null) t.putUUID("owner", owner);
            t.putString("ownerName", ownerName);
            CompoundTag sh = new CompoundTag();
            shares.forEach((k, v) -> sh.putInt(k.toString(), v));
            t.put("shares", sh);
            t.putInt("cond", condition);
            t.putString("state", state.name());
            if (port != null) t.putUUID("port", port);
            t.putInt("berth", berth);
            t.putLong("origin", origin.asLong());
            t.putInt("bow", bow.get3DDataValue());
            t.putInt("surface", surface);
            CompoundTag st = new CompoundTag();
            stowed.forEach((k, v) -> st.put(Long.toString(k), v));
            t.put("stowed", st);
            if (dest != null) t.putUUID("dest", dest);
            t.putLong("departAt", departAt);
            t.putLong("arriveAt", arriveAt);
            ListTag c = new ListTag();
            for (Lot l : cargo) c.add(l.save(reg));
            t.put("cargo", c);
            CompoundTag ps = new CompoundTag();
            passengers.forEach((k, v) -> ps.putUUID(k.toString(), v));
            t.put("pass", ps);
            ListTag cr = new ListTag();
            for (UUID u : crew) cr.add(StringTag.valueOf(u.toString()));
            t.put("crew", cr);
            ListTag lg = new ListTag();
            for (String s : log) lg.add(StringTag.valueOf(s));
            t.put("log", lg);
            t.putInt("yard", yard);
            if (booked > 0) t.putInt("booked", booked);
            t.putInt("voyages", voyages);
            t.putInt("earned", earned);
            t.putBoolean("insured", insured);
            t.putBoolean("cruise", cruise);
            t.putInt("cable", cable);
            t.putLong("launched", launchedDay);
            t.putBoolean("calling", calling);
            if (from != null) t.putUUID("from", from);
            t.putString("lastIn", lastIn);
            t.putString("lastOut", lastOut);
            t.putInt("landTotal", landTotal);
            if (!bilge.isEmpty()) t.putLongArray("bilge", bilge.stream().mapToLong(Long::longValue).toArray());
            if (!built.isEmpty() || !unbuilt.isEmpty()) t.put("fit", fittingTag());
            return t;
        }

        static Ship load(CompoundTag t, HolderLookup.Provider reg) {
            Ship s = new Ship();
            s.id = t.getUUID("id");
            s.name = t.getString("name");
            ShipClass k = ShipClass.byName(t.getString("kind"));
            s.kind = k == null ? ShipClass.BRIG : k;
            s.colour = DyeColor.byId(t.getInt("colour"));
            if (t.hasUUID("home")) s.home = t.getUUID("home");
            if (t.hasUUID("owner")) s.owner = t.getUUID("owner");
            s.ownerName = t.getString("ownerName");
            CompoundTag sh = t.getCompound("shares");
            for (String key : sh.getAllKeys()) {
                try { s.shares.put(UUID.fromString(key), sh.getInt(key)); } catch (IllegalArgumentException ignored) { }
            }
            s.condition = t.getInt("cond");
            try { s.state = State.valueOf(t.getString("state")); } catch (IllegalArgumentException e) { s.state = State.MOORED; }
            if (t.hasUUID("port")) s.port = t.getUUID("port");
            s.berth = t.getInt("berth");
            s.origin = BlockPos.of(t.getLong("origin"));
            s.bow = Direction.from3DDataValue(t.getInt("bow"));
            s.surface = t.getInt("surface");
            CompoundTag st = t.getCompound("stowed");
            for (String key : st.getAllKeys()) s.stowed.put(Long.parseLong(key), st.getCompound(key));
            if (t.hasUUID("dest")) s.dest = t.getUUID("dest");
            s.departAt = t.getLong("departAt");
            s.arriveAt = t.getLong("arriveAt");
            for (Tag x : t.getList("cargo", Tag.TAG_COMPOUND)) s.cargo.add(Lot.load((CompoundTag) x, reg));
            CompoundTag ps = t.getCompound("pass");
            for (String key : ps.getAllKeys()) {
                try { s.passengers.put(UUID.fromString(key), ps.getUUID(key)); } catch (RuntimeException ignored) { }
            }
            for (Tag x : t.getList("crew", Tag.TAG_STRING)) {
                try { s.crew.add(UUID.fromString(x.getAsString())); } catch (IllegalArgumentException ignored) { }
            }
            for (Tag x : t.getList("log", Tag.TAG_STRING)) s.log.add(x.getAsString());
            s.yard = t.getInt("yard");
            s.booked = t.getInt("booked");
            s.voyages = t.getInt("voyages");
            s.earned = t.getInt("earned");
            s.insured = t.getBoolean("insured");
            s.cruise = t.getBoolean("cruise");
            s.cable = t.getInt("cable");
            s.launchedDay = t.contains("launched") ? t.getLong("launched") : -1;
            s.calling = t.getBoolean("calling");
            if (t.hasUUID("from")) s.from = t.getUUID("from");
            s.lastIn = t.getString("lastIn");
            s.lastOut = t.getString("lastOut");
            s.landTotal = t.getInt("landTotal");
            for (long b : t.getLongArray("bilge")) s.bilge.add(b);
            if (t.contains("fit")) {
                CompoundTag f = t.getCompound("fit");
                CompoundTag b = f.getCompound("set");
                for (String key : b.getAllKeys()) {
                    try {
                        s.built.put(Long.parseLong(key), net.minecraft.nbt.NbtUtils.readBlockState(reg.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK), b.getCompound(key)));
                    } catch (RuntimeException ignored) { }
                }
                for (long o : f.getLongArray("off")) s.unbuilt.add(o);
                s.fitting = f.getInt("v");
            }
            return s;
        }
    }

    // ================================================================== the books

    /** The world's ships (on the overworld's data). */
    public static final class Book extends com.jrpetty.mcassistant.SavedBook {
        final Map<UUID, Ship> ships = new LinkedHashMap<>();
        /** Coin owed to players from their ships and their shares, till they draw it. */
        final Map<UUID, Integer> owed = new LinkedHashMap<>();
        /** [harbour] Players' freight landed and waiting at a harbour office for them: "player|port" -> the goods. */
        final Map<String, List<ItemStack>> parcels = new LinkedHashMap<>();

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag l = new ListTag();
            for (Ship s : ships.values()) l.add(s.save(reg));
            tag.put("ships", l);
            CompoundTag o = new CompoundTag();
            owed.forEach((k, v) -> o.putInt(k.toString(), v));
            tag.put("owed", o);
            CompoundTag pc = new CompoundTag();
            parcels.forEach((k, v) -> {
                ListTag items = new ListTag();
                for (ItemStack st : v) if (!st.isEmpty()) items.add(st.save(reg));
                pc.put(k, items);
            });
            tag.put("parcels", pc);
            return tag;
        }

        static Book load(CompoundTag tag, HolderLookup.Provider reg) {
            Book b = new Book();
            CompoundTag o = tag.getCompound("owed");
            for (String k : o.getAllKeys()) {
                try { b.owed.put(UUID.fromString(k), o.getInt(k)); } catch (IllegalArgumentException ignored) { }
            }
            CompoundTag pc = tag.getCompound("parcels");
            for (String k : pc.getAllKeys()) {
                List<ItemStack> goods = new ArrayList<>();
                for (Tag x : pc.getList(k, Tag.TAG_COMPOUND)) goods.add(ItemStack.parseOptional(reg, (CompoundTag) x));
                b.parcels.put(k, goods);
            }
            for (Tag x : tag.getList("ships", Tag.TAG_COMPOUND)) {
                Ship s = Ship.load((CompoundTag) x, reg);
                b.ships.put(s.id, s);
            }
            return b;
        }
    }

    private static final String ID = "mc_assistant_ships";
    @Nullable private static Book book;

    @Nullable
    static Book book(@Nullable ServerLevel any) {
        if (book != null) return book;
        if (any == null || any.getServer() == null) return null;
        ServerLevel ow = any.getServer().overworld();
        book = ow.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Book::new, Book::load, null), ID);
        return book;
    }

    static void dirty() {
        if (book != null) book.setDirty();
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent e) {
        book = null;
        com.jrpetty.mcassistant.block.ShipWheelBlock.helm = ShipHelm::use;
    }

    public static void resetForTests(ServerLevel level) {
        Book b = book(level);
        if (b != null) {
            b.ships.clear();
            b.owed.clear();
            b.setDirty();
        }
        Port.resetForTests();
        Docks.resetForTests();
    }

    /** Takes a town's ships off the slip (a test asking the council afresh, whatever it ordered while the town was set up). */
    public static void clearYardForTests(ServerLevel level, UUID town) {
        Book b = book(level);
        if (b == null) return;
        b.ships.values().removeIf(s -> town.equals(s.home) && s.state == State.YARD);
        b.setDirty();
    }

    /** Every ship. */
    public static List<Ship> all(@Nullable ServerLevel level) {
        Book b = book(level);
        return b == null ? List.of() : new ArrayList<>(b.ships.values());
    }

    @Nullable
    public static Ship get(@Nullable ServerLevel level, @Nullable UUID id) {
        Book b = book(level);
        return b == null || id == null ? null : b.ships.get(id);
    }

    /** A town's ships (its own, and those owned by its players with it as their home port). */
    public static List<Ship> of(ServerLevel level, UUID town) {
        List<Ship> out = new ArrayList<>();
        for (Ship s : all(level)) if (town.equals(s.home)) out.add(s);
        return out;
    }

    /** The ships lying at (or bound for) a port now. */
    public static List<Ship> at(ServerLevel level, UUID port) {
        List<Ship> out = new ArrayList<>();
        for (Ship s : all(level)) if (port.equals(s.port) && s.state != State.WRECKED) out.add(s);
        return out;
    }

    static void add(ServerLevel level, Ship s) {
        Book b = book(level);
        if (b == null) return;
        b.ships.put(s.id, s);
        b.setDirty();
    }

    static void log(Ship s, long day, String what) {
        s.log.add(0, "Day " + day + ": " + what);
        while (s.log.size() > 12) s.log.remove(s.log.size() - 1);
        dirty();
    }

    // ================================================================== names

    private static final String[] NAMES = { "Endeavour", "Good Intent", "Prosperity", "Mary Rose", "Fair Rosamund", "Swallow", "Dove",
        "Providence", "Hopewell", "Industry", "Adventure", "Unity", "Speedwell", "Merchant's Hope", "Lively", "Content", "Defiance",
        "Bountiful", "Kittiwake", "Sea Lark", "Constant", "Plenty", "Ambition", "Diligence", "Thrift", "Steadfast" };

    /** A name for a new ship of this town (not one already afloat). */
    static String name(ServerLevel level, UUID town, ShipClass kind) {
        java.util.Set<String> taken = new java.util.HashSet<>();
        for (Ship s : all(level)) taken.add(s.name);
        java.util.Random r = new java.util.Random(town.getLeastSignificantBits() ^ all(level).size() * 7919L);
        for (int i = 0; i < 40; i++) {
            String n = (i > 20 ? Villages.name(town) + " " : "") + NAMES[r.nextInt(NAMES.length)];
            if (!taken.contains(n)) return n;
        }
        return Villages.name(town) + " " + (all(level).size() + 1);
    }

    // ================================================================== the server's tick

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        int t = event.getServer().getTickCount();
        if (t % 20 != 11) return;
        Guard.run("ships", () -> {
            ServerLevel level = event.getServer().overworld();
            for (Ship s : all(level)) tick(level, s);
        });
    }

    /** Tests: one of the books' rounds, now, for every ship. */
    public static void tickForTests(ServerLevel level) {
        for (Ship s : all(level)) tick(level, s);
    }

    static void tick(ServerLevel level, Ship s) {
        if (!s.bilge.isEmpty() && entity(level, s) == null) Bilge.floodBack(level, s);
        switch (s.state) {
            case YARD -> Shipyard.tick(level, s);
            case MOORED -> moored(level, s);
            case CASTING_OFF -> castingOff(level, s);
            case OUTBOUND, INBOUND -> underWay(level, s);
            case AT_SEA -> atSea(level, s);
            default -> { }
        }
    }

    /** [ShipEntity.tick] A ship under sail: nothing to do here between the books' rounds (they read her). */
    static void entityTick(ShipEntity e) {
        if (e.tickCount % 20 != 0) return;
        if (e.isVisitor()) {
            if (!ShipCalls.ours(e)) e.discard();                                 // a visiting ship the harbour has forgotten
            return;
        }
        Ship s = get((ServerLevel) e.level(), e.shipId());
        if (s == null || !e.getUUID().equals(s.entity)) e.discard();             // a ship the books have forgotten
    }

    @Nullable
    static ShipEntity entity(ServerLevel level, Ship s) {
        return s.entity != null && level.getEntity(s.entity) instanceof ShipEntity e && e.isAlive() ? e : null;
    }

    static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    // ================================================================== moored

    static void moored(ServerLevel level, Ship s) {
        if (s.port == null) return;
        Villages.Village v = Villages.get(s.port);
        if (v == null) return;
        if (Voyages.FORCE_BOOKS || TownLod.away(s.port) || !Arrived.at(level, s.origin)) {
            Voyages.toBooks(level, s);                                           // her port asleep (nobody near): her calls go on in the books
            return;
        }
        long now = level.getGameTime();
        // Her anchor let go, link by link, and her gangplank down.
        if (s.cable < cableLength(level, s)) {
            letGo(level, s);
            return;
        }
        gangplank(level, s, true);
        if (level.getGameTime() % 60L < 20L) {
            BlockPos[] gw = gangwayPlaces(level, s);
            if (gw != null) {
                for (ServerPlayer pl : level.players()) {
                    if (pl.distanceToSqr(Vec3.atCenterOf(gw[0])) < 3.5 * 3.5) {
                        String m = manifest(s);
                        pl.displayClientMessage(net.minecraft.network.chat.Component.literal(s.name + ": " + Docks.doing(level, s)
                            + (m.isEmpty() ? "" : ". Manifest: " + m) + (s.dest == null ? "" : ". Bound for " + Villages.name(s.dest))), true);
                    }
                }
            }
        }
        if (level.getGameTime() % 100L < 20L) {
            for (ServerPlayer pl : level.players()) {
                if (pl.distanceToSqr(centre(s.origin)) < 40 * 40 && onBoard(level, s, pl)) {
                    FeatHints.hint(level, s.port, s.origin, "ship_aboard", "Aboard " + s.name + ": her hold is below by the companion stairs."
                        + " Stay on deck when she sails to go with her. The Harbour page has her voyages.");
                }
            }
        }
        ShipCrew.keep(level, v, s);
        repair(level, v, s);
        Docks.work(level, v, s);
        if (s.dest == null) Voyages.plan(level, s);
        if (s.dest != null && now >= s.departAt && Docks.done(level, s) && Voyages.fair(level, s)) {
            s.castStep = 1;
            s.state = State.CASTING_OFF;
            dirty();
        }
    }

    /**
     * Her repairs at home (a port with a slip is her dry dock: the shipwright's hands caulk and plank her where she lies):
     * once a day below four in five, ten in the hundred of her soundness for four planks out of the stores.
     */
    static void repair(ServerLevel level, Villages.Village v, Ship s) {
        if (s.condition >= 80 || s.home == null || !s.home.equals(s.port) || Port.slip(level, s.home, ShipClass.CUTTER) == null) return;
        String key = "hb.repaired." + s.id;
        long day = day(level);
        if (Harbours.parse(Ledger.note(s.home, key)) == day) return;
        if (!TownWork.take(level, v, st -> st.is(net.minecraft.tags.ItemTags.PLANKS), 4)) return;
        Ledger.note(s.home, key, Long.toString(day));
        if (s.owner != null) ShipBooks.cost(level, s, "repairs", 4);          // her owner's: the yard's planks and its hands, out of her books
        s.condition = Math.min(100, s.condition + 10);
        log(s, day, "caulked and planked in the yard: " + s.condition + "% sound");
        dirty();
    }

    /** How long her anchor's cable runs from the cathead to the bottom. */
    static int cableLength(ServerLevel level, Ship s) {
        BlockPos a = anchorPos(s);
        if (a == null) return 0;
        int n = 0;
        for (BlockPos p = a.below(); n < 12 && p.getY() > level.getMinBuildHeight(); p = p.below()) {
            BlockState st = level.getBlockState(p);
            if (!(st.is(Blocks.WATER) || st.is(Blocks.CHAIN) || st.is(HarbourItems.ANCHOR.get()) || st.isAir())) break;
            n++;
        }
        return n;
    }

    /** Her starboard anchor's cathead place (the side away from the wharf: her anchor goes down on the sea's side). */
    @Nullable
    static BlockPos anchorPos(Ship s) {
        ShipDesign.Plan p = s.plan();
        if (p.starboardAnchor == null) return null;
        int[] a = Voyages.seaSide(s) > 0 ? p.starboardAnchor : p.portAnchor;
        return ShipPlace.at(s.origin, s.bow, a[0], a[1], a[2]);
    }

    /** One link of her cable let down (the anchor going before it), with the chain's rattle. */
    static void letGo(ServerLevel level, Ship s) {
        BlockPos a = anchorPos(s);
        if (a == null) {
            s.cable = 99;
            return;
        }
        BlockState anchor = level.getBlockState(a.below(s.cable));
        BlockPos at = a.below(s.cable);
        BlockPos next = at.below();
        BlockState nb = level.getBlockState(next);
        if (!(nb.is(Blocks.WATER) || nb.isAir())) {
            s.cable = 99;
            dirty();
            return;
        }
        if (anchor.is(HarbourItems.ANCHOR.get())) {
            BlockState chain = Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y)
                .setValue(BlockStateProperties.WATERLOGGED, at.getY() <= s.surface);
            level.setBlock(at, chain, ShipPlace.FLAGS);
            level.setBlock(next, anchor.setValue(BlockStateProperties.WATERLOGGED, next.getY() <= s.surface), ShipPlace.FLAGS);
            level.playSound(null, at, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.0F, 0.7F);
            if (next.getY() == s.surface) level.playSound(null, at, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 1.0F, 0.8F);
        }
        s.cable++;
        dirty();
    }

    /** One link weighed: the anchor drawn up a block, the chain coming in over it. True when it is home at the cathead. */
    static boolean weigh(ServerLevel level, Ship s) {
        BlockPos a = anchorPos(s);
        if (a == null || s.cable <= 0 || s.cable >= 99) {
            s.cable = 0;
            return true;
        }
        BlockPos at = a.below(s.cable);
        BlockState st = level.getBlockState(at);
        if (st.is(HarbourItems.ANCHOR.get())) {
            BlockPos up = at.above();
            level.setBlock(at, at.getY() <= s.surface ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), ShipPlace.FLAGS);
            level.setBlock(up, st.setValue(BlockStateProperties.WATERLOGGED, up.getY() <= s.surface), ShipPlace.FLAGS);
            level.playSound(null, at, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 1.2F, 0.6F);
        }
        s.cable--;
        dirty();
        return s.cable <= 0;
    }

    /** Her gangplank, down to the wharf (or up). */
    static void gangplank(ServerLevel level, Ship s, boolean down) {
        BlockPos[] g = gangwayPlaces(level, s);
        if (g == null) return;
        BlockPos p = g[1];
        BlockState now = level.getBlockState(p);
        ShipDesign.Plan plan = s.plan();
        boolean step = p.getY() < s.surface + plan.mainDeck;
        BlockState plank = step ? Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, towardShip(level, s, p))
            : Blocks.SPRUCE_PLANKS.defaultBlockState();
        if (p.getY() == s.surface + plan.mainDeck && plan.mainDeck == Port.DECK + 1) {
            plank = Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, towardShip(level, s, p));
        }
        if (down && (now.is(Blocks.WATER) || now.isAir())) {
            level.setBlock(p, plank, ShipPlace.FLAGS);
            level.playSound(null, p, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8F, 0.8F);
        } else if (!down && (now.is(Blocks.SPRUCE_STAIRS) || now.is(Blocks.SPRUCE_PLANKS))) {
            level.setBlock(p, p.getY() <= s.surface ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), ShipPlace.FLAGS);
            level.playSound(null, p, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 0.8F, 0.8F);
        }
    }

    /** The way from the gangplank's place into her (toward her middle). */
    static Direction towardShip(ServerLevel level, Ship s, BlockPos plank) {
        BlockPos mid = ShipPlace.at(s.origin, s.bow, s.plan().gangway[0], 0, 0);
        int dx = mid.getX() - plank.getX(), dz = mid.getZ() - plank.getZ();
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    /** [wharf, plank] at her berth, or null if she is not at one. */
    @Nullable
    static BlockPos[] gangwayPlaces(ServerLevel level, Ship s) {
        if (s.port == null || s.berth >= 9) return null;
        Harbours.Shore sh = Harbours.shore(s.port);
        Port.Layout l = Port.layout(level, s.port);
        if (sh == null || l == null) return null;
        for (Port.Berth b : Port.berths(level, s.port)) if (b.index() == s.berth) return Port.gangway(sh, l, b, s.kind);
        return null;
    }

    // ================================================================== casting off

    static void castingOff(ServerLevel level, Ship s) {
        if (!Arrived.at(level, s.origin)) {
            Voyages.toBooks(level, s);
            return;
        }
        long day = day(level);
        switch (s.castStep) {
            case 1 -> {
                Docks.standDown(s);
                ShipCrew.allAboard(level, s);
                level.playSound(null, place(s, s.plan().hatch[0], 0, s.plan().mainDeck + 1), SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.8F);   // her hatch battened
                gangplank(level, s, false);
                level.playSound(null, s.origin, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1.5F, 1.0F);
                s.castStep = 2;
            }
            case 2 -> {
                if (weigh(level, s)) s.castStep = 3;
            }
            case 3 -> {
                boolean seen = Blink.seenAt(level, s.origin.getX(), s.origin.getZ(), 64);
                if (seen && (!HarbourConfig.movement() || underSail(level) >= HarbourConfig.maxUnderSail())) {
                    return;                                                      // [harbour] in sight and she may not sail out: she waits (never vanishes from her berth)
                }
                if (!seen) {
                    // Nobody to see her go (or the ships do not move): she is taken up and is at sea.
                    takeUp(level, s, false);
                    Voyages.sailed(level, s);
                    s.state = State.AT_SEA;
                    log(s, day, "sailed for " + Villages.name(s.dest));
                } else {
                    ShipEntity e = takeUp(level, s, true);
                    if (e == null) return;
                    Voyages.orderOut(level, s, e);
                    s.state = State.OUTBOUND;
                    Voyages.sailed(level, s);
                    log(s, day, "sailed for " + Villages.name(s.dest));
                }
                s.castStep = 0;
            }
            default -> s.castStep = 1;
        }
        dirty();
    }

    /**
     * Take her up off her berth: what is in her hold kept in the books, her blocks given back to the sea, and (if she is to
     * be seen) a ship under sail put where she lay with everybody on her deck aboard. The ship, or null.
     */
    @Nullable
    static ShipEntity takeUp(ServerLevel level, Ship s, boolean sail) {
        ShipDesign.Plan plan = s.plan();
        List<Entity> riders = new ArrayList<>();
        if (sail) {
            AABB box = ShipPlace.box(plan, s.origin, s.bow).inflate(0.5, 2, 0.5);
            for (Entity e : level.getEntities((Entity) null, box, x -> x instanceof Player || x instanceof VillageFolkEntity)) {
                if (onBoard(level, s, e)) riders.add(e);
            }
        }
        if (ShipFit.capture(level, s) > 0) plan = s.plan();                  // what her people set aboard her goes with her
        s.stowed.clear();
        s.stowed.putAll(ShipPlace.remove(level, plan, s.origin, s.bow, s.surface));
        if (!sail) {
            ShipCrew.discard(level, s);
            s.entity = null;
            return null;
        }
        ShipEntity e = HarbourItems.SHIP.get().create(level);
        if (e == null) return null;
        e.setUp(s.id, s.kind, s.colour, s.name, s.bow);
        e.setFitting(s.fittingTag());
        e.moveTo(s.origin.getX() + 0.5, s.origin.getY(), s.origin.getZ() + 0.5, 0, 0);
        level.addFreshEntity(e);
        s.entity = e.getUUID();
        for (Entity r : riders) e.board(r);
        dirty();
        return e;
    }

    /** Is this one standing on her (on a block of hers, or in her)? */
    static boolean onBoard(ServerLevel level, Ship s, Entity e) {
        ShipDesign.Plan plan = s.plan();
        Map<Long, ShipDesign.Cell> m = plan.byKey();
        BlockPos feet = e.blockPosition();
        for (int dy = 0; dy <= 1; dy++) {
            BlockPos below = feet.below(dy);
            int[] f = frameOf(s, below);
            ShipDesign.Cell c = m.get(ShipDesign.pack(f[0], f[1], f[2]));
            if (c != null && c.role() != ShipDesign.Role.AIR) return true;
        }
        return false;
    }

    /** A world place in her frame (a, b, y). */
    static int[] frameOf(Ship s, BlockPos p) {
        int dx = p.getX() - s.origin.getX(), dz = p.getZ() - s.origin.getZ(), y = p.getY() - s.origin.getY();
        return switch (s.bow) {
            case SOUTH -> new int[]{ dz, -dx, y };
            case WEST -> new int[]{ -dx, -dz, y };
            case NORTH -> new int[]{ -dz, dx, y };
            default -> new int[]{ dx, dz, y };
        };
    }

    // ================================================================== under way

    static void underWay(ServerLevel level, Ship s) {
        ShipEntity e = entity(level, s);
        if (e == null) {
            // Her ground let go (nobody near): she goes on in the books.
            s.entity = null;
            if (s.state == State.OUTBOUND) {
                s.state = State.AT_SEA;
            } else {
                Voyages.arriveUnseen(level, s);
            }
            dirty();
            return;
        }
        if (s.state == State.OUTBOUND) {
            boolean players = false;
            for (Entity r : e.getPassengers()) if (r instanceof ServerPlayer) players = true;
            if (players) {
                if (e.helmsman() != null) return;                                // a player has her helm: she goes where he steers
                if (Voyages.cruising(s) && e.idle() && s.owner != null && !e.helmOffered) {
                    // Her owner's turn round the bay: once she is warped out, the helm is his.
                    e.helmOffered = true;
                    for (Entity r : e.getPassengers()) {
                        if (r instanceof ServerPlayer sp && sp.getUUID().equals(s.owner)) {
                            e.takeHelm(sp);
                            sp.displayClientMessage(net.minecraft.network.chat.Component.literal("She is clear of the berth: you have the helm. W and S her canvas and way, A and D her rudder; sneak to leave it and she sails herself home."), false);
                            return;
                        }
                    }
                }
                Voyages.passageTick(level, s, e);                                // she really sails it, with them aboard
                return;
            }
            Voyages.endPassage(e);
            Voyages.keepLoaded(level, e);
            if (e.groundedFor() > 200) Voyages.turnBack(level, s, e);              // [harbour] she cannot get through: back, the way marked unfit                                        // the ground under her kept while she is seen
            boolean away = !Blink.seenAt(level, e.getX(), e.getZ(), 32);
            if (!away) {
                // [harbour] Still in sight with her orders done: she stands on out to sea (she is never taken off in sight).
                if (e.idle()) Voyages.standOn(level, s, e);
                return;
            }
            {
                ShipCrew.discard(level, s);
                e.ejectPassengers();
                e.discard();
                s.entity = null;
                s.state = State.AT_SEA;
                dirty();
            }
        } else {
            Voyages.keepLoaded(level, e);
            if (e.groundedFor() > 200 && e.helmsman() == null) {
                Voyages.turnBack(level, s, e);
                return;
            }
            if (e.idle()) Voyages.makeFast(level, s, e);
        }
    }

    static void atSea(ServerLevel level, Ship s) {
        Voyages.atSea(level, s);
    }

    /**
     * A player leaving the game while aboard a ship under way: put ashore at her port of call (by the pier's head), so he
     * is not left at sea when he comes back; his passage counts as made.
     */
    @SubscribeEvent
    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent ev) {
        if (!(ev.getEntity() instanceof ServerPlayer p) || !(p.getVehicle() instanceof ShipEntity e)) return;
        ServerLevel level = p.serverLevel();
        Ship s = get(level, e.shipId());
        if (s == null) return;
        UUID to = s.state == State.OUTBOUND ? (s.dest == null ? s.home : s.dest) : s.port;
        Harbours.Shore sh = to == null ? null : Harbours.shore(to);
        Voyages.letOff(e, p);
        if (sh != null) {
            BlockPos at = sh.onDeck(1, 0);
            p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot(), p.getXRot());
        }
        s.passengers.remove(p.getUUID());
        dirty();
        LOG.info("[MCA-HARBOUR] {} left the game aboard {}: put ashore at {}", p.getName().getString(), s.name, to == null ? "-" : Villages.name(to));
    }

    /** Riding a ship under way, nobody chokes in a wall (her course over a sandbar or past a pier's end puts no one in the stone). */
    @SubscribeEvent
    public static void onHurt(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent ev) {
        if (ev.getEntity().getVehicle() instanceof ShipEntity && ev.getSource().is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) ev.setCanceled(true);
    }

    private static final Map<UUID, Integer> TOLD = new java.util.concurrent.ConcurrentHashMap<>();

    /** No dismounting from a ship under way (a sneak tells you why); at her berth she is blocks, and you walk off. */
    @SubscribeEvent
    public static void onMount(EntityMountEvent e) {
        if (!e.isDismounting() || !(e.getEntityBeingMounted() instanceof ShipEntity ship) || e.getLevel().isClientSide) return;
        if (ship.isRemoved() || Voyages.letting(ship)) return;
        e.setCanceled(true);
        if (e.getEntityMounting() instanceof ServerPlayer p && p.tickCount - TOLD.getOrDefault(p.getUUID(), -1000) > 100) {
            TOLD.put(p.getUUID(), p.tickCount);
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(ship.shipName() + " is under way: walk her decks, and step ashore when she is made fast."), true);
        }
    }

    // ================================================================== new ships

    /** A new ship for a town (or a player of it), at its slip (or straight to a berth: the stage, the tests). */
    public static Ship create(ServerLevel level, UUID town, ShipClass kind, @Nullable Player owner) {
        Ship s = new Ship();
        s.home = town;
        s.port = town;
        s.kind = kind;
        s.colour = BorderMarkers.colourOf(town);
        s.name = name(level, town, kind);
        if (owner != null) {
            s.owner = owner.getUUID();
            s.ownerName = owner.getName().getString();
        }
        s.state = State.YARD;
        s.insured = kind == ShipClass.BRIG || kind == ShipClass.MERCHANTMAN;      // the big ships' cargoes are insured as a matter of course
        add(level, s);
        return s;
    }

    /** Tests: taken up off her berth into a ship under sail where she lies (everybody on her deck aboard), outbound. */
    @Nullable
    public static ShipEntity takeUpForTests(ServerLevel level, Ship s) {
        ShipEntity e = takeUp(level, s, true);
        if (e != null) s.state = State.OUTBOUND;
        return e;
    }

    /** Tests: her record as saved, and read again. */
    public static CompoundTag saveForTests(Ship s, HolderLookup.Provider reg) {
        return s.save(reg);
    }

    public static Ship loadForTests(CompoundTag t, HolderLookup.Provider reg) {
        return Ship.load(t, reg);
    }

    /** Tests: set down at her berth again (with what she carries). */
    public static boolean mooredAgainForTests(ServerLevel level, Ship s) {
        return moor(level, s, s.port, s.berth, false);
    }

    /** Tests and the stage: a ship set down whole at a berth of the town, moored there, at once. Null if it would not fit. */
    @Nullable
    public static Ship mooredForTests(ServerLevel level, UUID town, ShipClass kind, int berth) {
        Ship s = create(level, town, kind, null);
        if (!moor(level, s, town, berth, false)) {
            Book b = book(level);
            if (b != null) b.ships.remove(s.id);
            return null;
        }
        return s;
    }

    /** Set her down at a berth of this port now (whole), crew aboard if she has none. False if the berth is not there or not open. */
    static boolean moor(ServerLevel level, Ship s, UUID port, int berth, boolean force) {
        Harbours.Shore sh = Harbours.shore(port);
        Port.Layout l = Port.layout(level, port);
        if (sh == null || l == null) return false;
        Port.Berth b = null;
        for (Port.Berth x : Port.berths(level, port)) if (x.index() == berth) b = x;
        if (b == null) return false;
        BlockPos o = Port.originFor(sh, l, b, s.kind);
        ShipDesign.Plan plan = s.plan();
        if (!ShipPlace.loaded(level, plan, o, b.bow())) return false;
        BlockPos in = force ? null : ShipPlace.blocked(level, plan, o, b.bow(), sh.surface);
        if (in != null) {
            LOG.info("[MCA-HARBOUR] {} cannot be set down at {} berth {}: {} at {}", s.name, Villages.name(port), berth, level.getBlockState(in), in.toShortString());
            return false;
        }
        s.port = port;
        s.berth = berth;
        s.origin = o;
        s.bow = b.bow();
        s.surface = sh.surface;
        ShipPlace.place(level, plan, o, b.bow(), s.stowed, 0, -1);
        s.stowed.clear();
        s.state = State.MOORED;
        s.cable = 0;
        dirty();
        return true;
    }

    // ================================================================== the page

    /** The Harbour page's rows on the ships: in port, at sea, at the yard; each with her cargo and her log. */
    public static List<String> lines(ServerLevel level, Villages.Village v) {
        List<String> out = new ArrayList<>();
        UUID id = v.id();
        long now = level.getGameTime();
        List<Ship> here = at(level, id), mine = of(level, id);
        out.add("H|Ships in port");
        boolean any = false;
        for (Ship s : here) {
            if (s.state == State.AT_SEA && !s.calling || s.state == State.OUTBOUND || s.state == State.INBOUND) continue;
            any = true;
            out.add("L|" + s.name + " (" + s.kind.label + (s.home.equals(id) ? "" : ", of " + Villages.name(s.home)) + "): "
                + doing(level, s) + "; condition " + s.condition + "%.");
            for (String ml : manifestLines(s)) out.add("M|  " + ml);
        }
        if (!any) out.add("M|None just now.");
        out.add("H|Under way and due");
        any = false;
        for (Ship s : all(level)) {
            if (!(s.state == State.AT_SEA || s.state == State.OUTBOUND || s.state == State.INBOUND)) continue;
            if (s.calling && id.equals(s.port)) continue;                        // in port here (in the books): listed above
            if (!id.equals(s.home) && !id.equals(s.dest) && !id.equals(s.port)) continue;
            any = true;
            String eta = s.state == State.AT_SEA ? (s.arriveAt > now ? "due in " + Voyages.words(s.arriveAt - now) : "due any time")
                : s.state == State.OUTBOUND ? "standing out to sea" : "coming in now";
            if (s.calling) eta = doing(level, s);
            out.add("L|" + s.name + " (" + s.kind.label + "), " + (s.dest == null ? "at sea" : (s.from != null && !s.calling ? "from " + Villages.name(s.from) + ", " : "")
                + "bound for " + Villages.name(s.dest)) + ": " + eta + ".");
            String m = manifest(s);
            if (!m.isEmpty()) out.add("M|  Cargo: " + m + ".");
        }
        if (!any) out.add("M|No ship of the town's is at sea.");
        out.add("H|The town's fleet");
        if (mine.isEmpty()) out.add("M|The town has no ships of its own yet.");
        for (Ship s : mine) {
            out.add("L|" + s.name + ": " + s.kind.label + (s.owner != null ? ", " + s.ownerName + "'s own" : "") + "; " + s.voyages + " voyages, earned "
                + s.earned + " coin" + (s.insured ? "; insured" : "") + (s.shares.isEmpty() ? "" : "; " + s.shares.size() + " shareholders") + ".");
            String route = Voyages.route(level, s);
            if (!route.isEmpty()) out.add("M|  Her route: " + route + ".");
            if (!s.lastOut.isEmpty()) out.add("M|  Last took on: " + s.lastOut + ".");
            if (!s.lastIn.isEmpty()) out.add("M|  Last landed: " + s.lastIn + ".");
            if (!s.log.isEmpty()) out.add("M|  " + s.log.get(0));
        }
        out.addAll(Voyages.routeLines(level, v));
        return out;
    }

    /** What she is doing, in words. */
    static String doing(ServerLevel level, Ship s) {
        return switch (s.state) {
            case YARD -> "on the slip, " + Shipyard.progress(s) + "% built";
            case MOORED -> Docks.doing(level, s) + (s.dest == null ? "" : ", sails for " + Villages.name(s.dest)
                + (s.departAt > level.getGameTime() ? " in " + Voyages.words(s.departAt - level.getGameTime()) : " when loaded"));
            case CASTING_OFF -> "casting off";
            case OUTBOUND -> "standing out to sea";
            case AT_SEA -> s.calling && s.port != null ? "in port at " + Villages.name(s.port) + (s.dest == null ? "" : ", sails for " + Villages.name(s.dest)
                + (s.departAt > level.getGameTime() ? " in " + Voyages.words(s.departAt - level.getGameTime()) : " soon")) : "at sea";
            case INBOUND -> "coming in";
            case WRECKED -> "lost at sea";
        };
    }

    /** [harbour] Her manifest, a lot a line: what, from where, for where, its worth, and where it is in its handling. */
    public static List<String> manifestLines(Ship s) {
        List<String> out = new ArrayList<>();
        for (Lot l : s.cargo) {
            if (l.stack.isEmpty()) continue;
            String stage = switch (l.stage) {
                case Lot.PLANNED -> l.reserved ? "in the sender's stores, kept for her" : "in the stores";
                case Lot.CARRIED_ABOARD -> "being carried aboard";
                case Lot.ON_WHARF_IN -> "on the wharf for the crane";
                case Lot.ON_WHARF_OUT -> "landed on the wharf";
                case Lot.CARRIED_ASHORE -> "being carried to the warehouse";
                default -> "stowed";
            };
            String whose = l.shipment.equals("own") ? "her own trade" : l.shipment.equals("catch") ? "her catch"
                : l.shipment.startsWith(Voyages.FREIGHT) ? "a passenger's freight" : "a deal's load";
            out.add("Manifest: " + l.stack.getCount() + (l.want > l.stack.getCount() && l.stage == Lot.PLANNED ? "" : l.want > l.stack.getCount() ? " of " + l.want : "")
                + " " + l.stack.getHoverName().getString().toLowerCase(java.util.Locale.ROOT)
                + (l.from != null ? " from " + Villages.name(l.from) : "") + (l.to != null ? " for " + Villages.name(l.to) : "")
                + (l.value > 0 ? ", worth " + l.value + " coin" : "") + " (" + whose + "; " + stage + ")");
        }
        return out;
    }

    /** [harbour] A player's freight landed at this port: kept at the harbour office for him. */
    static void parcel(ServerLevel level, UUID player, UUID port, ItemStack goods) {
        Book b = book(level);
        if (b == null || goods.isEmpty()) return;
        b.parcels.computeIfAbsent(player + "|" + port, k -> new ArrayList<>()).add(goods.copy());
        b.setDirty();
    }

    /** His freight waiting at this port, taken (into his hands). */
    static List<ItemStack> collect(ServerLevel level, UUID player, UUID port) {
        Book b = book(level);
        if (b == null) return List.of();
        List<ItemStack> got = b.parcels.remove(player + "|" + port);
        b.setDirty();
        return got == null ? List.of() : got;
    }

    /** Tests: his freight waiting at a port. */
    public static List<ItemStack> parcelsForTests(ServerLevel level, UUID player, UUID port) {
        Book b = book(level);
        return b == null ? List.of() : b.parcels.getOrDefault(player + "|" + port, List.of());
    }

    /** Her cargo in a few words. */
    public static String manifest(Ship s) {
        Map<String, Integer> n = new LinkedHashMap<>();
        for (Lot l : s.cargo) {
            if (l.stack.isEmpty()) continue;
            String w = l.stack.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
            String where = l.stage == Lot.PLANNED ? " (ashore)" : l.stage == Lot.ABOARD ? "" : " (in hand)";
            n.merge(w + (l.to == null ? "" : " for " + Villages.name(l.to)) + where, l.stack.getCount(), Integer::sum);
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : n.entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getValue()).append(" ").append(e.getKey());
        }
        return sb.toString();
    }

    /** How many items her hold has in it now (her blocks, or her books at sea). */
    public static int holdCount(ServerLevel level, Ship s) {
        int n = 0;
        if (s.blocks()) {
            for (int[] h : s.plan().holds) {
                if (level.getBlockEntity(ShipPlace.at(s.origin, s.bow, h[0], h[1], h[2])) instanceof Container c) {
                    for (int i = 0; i < c.getContainerSize(); i++) n += c.getItem(i).getCount();
                }
            }
        } else {
            for (CompoundTag t : s.stowed.values()) {
                for (Tag x : t.getList("Items", Tag.TAG_COMPOUND)) n += ((CompoundTag) x).getInt("count");
            }
        }
        return n;
    }

    /** Tests: is the place one of her hold's? */
    public static List<BlockPos> holdPlaces(Ship s) {
        List<BlockPos> out = new ArrayList<>();
        for (int[] h : s.plan().holds) out.add(ShipPlace.at(s.origin, s.bow, h[0], h[1], h[2]));
        return out;
    }

    /** A place on her (her frame) in the world, where she lies. */
    public static BlockPos place(Ship s, int a, int b, int y) {
        return ShipPlace.at(s.origin, s.bow, a, b, y);
    }

    @SuppressWarnings("unused")
    private static int unused(Block b) {
        return 0;
    }

    /** Ships moving under sail right now (the cap and the LOD). */
    static int underSail(ServerLevel level) {
        int n = 0;
        for (Ship s : all(level)) if (entity(level, s) != null) n++;
        return n;
    }

    /** Players riding her now. */
    static List<ServerPlayer> playersAboard(ShipEntity e) {
        List<ServerPlayer> out = new ArrayList<>();
        for (Entity r : e.getPassengers()) if (r instanceof ServerPlayer p) out.add(p);
        return out;
    }

    /** The blink of darkness over a passage. */
    static void darken(ServerPlayer p) {
        p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 50, 0, false, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false, false));
    }

    static Vec3 centre(BlockPos p) {
        return Vec3.atBottomCenterOf(p);
    }
}
