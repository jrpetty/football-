package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [became99] What a player's work became. The iron a player brings up goes into the stores with everybody else's, and that was the
 * last they heard of it; the shift's end says how much, and nothing said what for.
 *
 * <p>So the town keeps an eye on it. What a player puts into the stores (a shift's goods, a commission's, an order's, a sale's) is
 * noted, and followed as the town uses it: the ore through the furnace to the ingot, the ingot through the smith's hands to the
 * helmet, the helmet onto somebody's head; the wheat to the loaf and the loaf to whoever ate it; the logs into the building going
 * up. Only what really was taken is told, by whoever really took it. (The stores don't keep one hand's iron apart from the next's:
 * the first taken out is the first put in.)
 *
 * <p>It is told by the folk it came to, when they are next by ("New helmet. That's your iron, the smith says."), or by somebody
 * who knows of it; a word every few minutes at most. The Jobs page lists the last of it under the player's work in the town.
 *
 * <p>Kept with the player's record of belonging to the town, so it outlasts a restart. Nothing is looked at in a town no player has
 * brought anything to.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class WorkBecame {

    private WorkBecame() {}

    /** What became of it: eaten, built into something, made into something, worn or carried, burning down the mine, sold to a firm. */
    enum Kind { EAT, BUILD, MADE, HAVE, LIGHT, FIRM }

    /** The most lots followed and tales kept, how long a lot is followed (days), and how often a word is said (ticks). */
    static final int LOTS = 40, TALES = 16, FOLLOWED = 10, EVERY = 3600;
    /** How near the folk it came to must be to say so, and how near another who knows of it. */
    static final double SELF_NEAR = 12, OTHER_NEAR = 8;

    /** The trades that take tools and armour out to mend, mark or sell, not to use. */
    private static final java.util.Set<StationTask> DEALS_IN_GEAR = java.util.EnumSet.of(StationTask.SMITH, StationTask.ENCHANT, StationTask.TAILOR,
        StationTask.SHOP, StationTask.FLETCHER, StationTask.BANK);

    /** town -> the players with something of theirs in its stores. Built from what is kept, the first time it is asked for. */
    private static final Map<UUID, List<UUID>> OPEN = new ConcurrentHashMap<>();
    @Nullable private static Object openOf;
    /** player -> when it last heard. */
    private static final Map<UUID, Long> HEARD = new ConcurrentHashMap<>();

    public static void resetForTests() {
        OPEN.clear();
        HEARD.clear();
        openOf = null;
        making = null;
    }

    // ------------------------------------------------------------------ brought in

    /** Goods of this player's into this town's stores. */
    static void brought(@Nullable Player p, @Nullable UUID town, ItemStack st) {
        if (p == null || town == null || st.isEmpty() || !(p.level() instanceof ServerLevel level)) return;
        add(town, p.getUUID(), st.getItem(), st.getItem(), st.getCount(), level.getDayTime() / 24000L);
    }

    private static void add(UUID town, UUID player, Item now, Item origin, int n, long day) {
        if (n <= 0) return;
        List<UUID> open = open(town);
        if (!open.contains(player)) open.add(player);
        ListTag lots = list(Belonging.sub(Belonging.town(player, town), "became"), "lots");
        String i = id(now), o = id(origin);
        Belonging.dirty();
        for (int k = lots.size() - 1; k >= 0; k--) {
            CompoundTag t = lots.getCompound(k);
            if (t.getString("i").equals(i) && t.getString("o").equals(o) && t.getLong("d") == day) {
                t.putInt("n", t.getInt("n") + n);
                return;
            }
        }
        CompoundTag t = new CompoundTag();
        t.putString("i", i);
        t.putString("o", o);
        t.putInt("n", n);
        t.putLong("d", day);
        lots.add(t);
        while (lots.size() > LOTS) lots.remove(0);
    }

    /** The players with something in this town's stores (a list to add to). */
    private static List<UUID> open(UUID town) {
        Object store = Belonging.store();
        if (openOf != store) {
            OPEN.clear();
            openOf = store;
            CompoundTag players = Belonging.sub(Belonging.store().root, "players");
            for (String p : players.getAllKeys()) {
                CompoundTag towns = players.getCompound(p).getCompound("towns");
                for (String t : towns.getAllKeys()) {
                    if (towns.getCompound(t).getCompound("became").getList("lots", Tag.TAG_COMPOUND).isEmpty()) continue;
                    try {
                        OPEN.computeIfAbsent(UUID.fromString(t), x -> new ArrayList<>()).add(UUID.fromString(p));
                    } catch (IllegalArgumentException e) {
                        // not an id: nothing of ours
                    }
                }
            }
        }
        return OPEN.computeIfAbsent(town, x -> new ArrayList<>());
    }

    // ------------------------------------------------------------------ taken out

    /** A thing being made at the bench (Bench.take): what of a player's has gone into it so far. */
    private static final class Making {
        final Bench.Plan plan;
        final UUID town;
        final Item main;                                                    // what it is mostly made of, by worth
        final List<Object[]> parts = new ArrayList<>();                      // {player, the item taken, its origin, how many, its day}

        Making(Bench.Plan plan, UUID town) {
            this.plan = plan;
            this.town = town;
            Item best = Items.AIR;
            double most = -1;
            for (Map.Entry<Item, Integer> e : plan.takes.entrySet()) {
                double w = Barter.worth(new ItemStack(e.getKey())) * e.getValue();
                if (w > most) { most = w; best = e.getKey(); }
            }
            this.main = best;
        }
    }

    @Nullable private static Making making;

    /** The makings of this are about to be taken out of the stores. */
    static void making(UUID town, Bench.Plan plan) {
        making = plan.target == null || open(town).isEmpty() ? null : new Making(plan, town);
    }

    /** They have been ({@code ok}), and the thing is made; or the stores hadn't them, and they went back. */
    static void made(ServerLevel level, @Nullable VillageFolkEntity f, boolean ok) {
        Making m = making;
        making = null;
        if (m == null || m.parts.isEmpty()) return;
        long day = level.getDayTime() / 24000L;
        for (Object[] x : m.parts) {
            UUID player = (UUID) x[0];
            Item took = (Item) x[1], origin = (Item) x[2];
            int n = (int) x[3];
            if (!ok) {
                add(m.town, player, took, origin, n, (long) x[4]);
                continue;
            }
            if (took != m.main) continue;                                    // two logs in the handle don't make it your pickaxe
            int need = Math.max(1, m.plan.takes.getOrDefault(took, n));
            int units = (int) Math.floor(m.plan.made * (double) n / need + 0.5);
            if (units <= 0) continue;
            add(m.town, player, m.plan.target, origin, units, day);
            if (lasting(m.plan.target)) tale(m.town, player, Kind.MADE, origin, m.plan.target, units, f, "", day, level.getGameTime());
        }
    }

    /** Something that is kept and used, not used up: a tool, a weapon, armour, a bed. */
    static boolean lasting(Item it) {
        return new ItemStack(it).getMaxStackSize() == 1 && it != Items.POTION && !new ItemStack(it).has(DataComponents.FOOD);
    }

    /** Goods out of the stores (MarketMaker.taken): if any were a player's, where they went. */
    static void gone(ServerLevel level, UUID town, ItemStack st, int k, Accounts.Resolved r) {
        List<UUID> open = open(town);
        if (open.isEmpty()) return;
        VillageFolkEntity actor = Accounts.actor();
        Item it = st.getItem();
        Making m = making != null && making.town.equals(town) ? making : null;
        // Where it is going: told only if it is somewhere worth the telling.
        Kind kind = null;
        String place = "";
        Item turned = null;
        if (m == null) {
            if (actor == null) return;
            StationTask t = actor.stationTask();
            if (t == StationTask.HAUL || t == StationTask.STORE) return;      // on its way to somebody else
            if (t == StationTask.SMELT && (turned = fired(it)) != null) kind = null;
            else if (r.purpose() == Accounts.Purpose.BUILD) {
                place = Villages.buildingOf(town, actor.getUUID());
                if (place.isEmpty()) return;
                kind = Kind.BUILD;
            } else if (st.has(DataComponents.FOOD)) {
                if (r.purpose() != Accounts.Purpose.FOOD) return;
                kind = Kind.EAT;
            } else if (lasting(it) && r.account().kind() != Accounts.Kind.FREE && (r.purpose() == Accounts.Purpose.PERSONAL || st.isDamageableItem() && !DEALS_IN_GEAR.contains(t))) kind = Kind.HAVE;
            else if (it == Items.TORCH && t == StationTask.MINE) kind = Kind.LIGHT;
            else if (r.account().kind() == Accounts.Kind.FIRM) {
                Business b = Businesses.of(town, r.account().key());
                if (b == null || b.town()) return;
                kind = Kind.FIRM;
                place = b.name;
            } else return;
        }
        long day = level.getDayTime() / 24000L;
        int left = k;
        String i = id(it);
        for (int q = 0; q < open.size() && left > 0; q++) {
            UUID player = open.get(q);
            CompoundTag b = Belonging.sub(Belonging.town(player, town), "became");
            ListTag lots = list(b, "lots");
            List<Object[]> took = new ArrayList<>();
            for (int j = 0; j < lots.size() && left > 0; j++) {
                CompoundTag lot = lots.getCompound(j);
                if (day - lot.getLong("d") > FOLLOWED) { lots.remove(j--); continue; }
                if (!lot.getString("i").equals(i)) continue;
                int n = Math.min(left, lot.getInt("n"));
                left -= n;
                took.add(new Object[]{ player, it, item(lot.getString("o"), it), n, lot.getLong("d") });
                if (n >= lot.getInt("n")) lots.remove(j--);
                else lot.putInt("n", lot.getInt("n") - n);
            }
            if (took.isEmpty()) {
                if (lots.isEmpty()) open.remove(q--);
                continue;
            }
            Belonging.dirty();
            for (Object[] x : took) {
                if (m != null) m.parts.add(x);
                else if (turned != null) add(town, player, turned, (Item) x[2], (int) x[3], day);
                else tale(town, player, kind, (Item) x[2], it, (int) x[3], actor, place, day, level.getGameTime());
            }
        }
    }

    /** What the smelter makes of this, one for one, or null. */
    @Nullable
    private static Item fired(Item it) {
        if (it == Items.RAW_IRON) return Items.IRON_INGOT;
        if (it == Items.RAW_GOLD) return Items.GOLD_INGOT;
        if (it == Items.RAW_COPPER) return Items.COPPER_INGOT;
        if (it == Items.SAND || it == Items.RED_SAND) return Items.GLASS;
        if (it == Items.CLAY_BALL) return Items.BRICK;
        if (it == Items.COBBLESTONE) return Items.STONE;
        if (new ItemStack(it).is(ItemTags.LOGS)) return Items.CHARCOAL;
        return null;
    }

    // ------------------------------------------------------------------ the tales

    private static void tale(UUID town, UUID player, Kind kind, Item origin, Item it, int n, @Nullable VillageFolkEntity who, String place, long day, long now) {
        ListTag tales = list(Belonging.sub(Belonging.town(player, town), "became"), "tales");
        String o = id(origin), i = id(it), name = who == null ? "" : who.displayNameCap();
        for (int j = tales.size() - 1; j >= 0; j--) {
            CompoundTag t = tales.getCompound(j);
            if (!t.getString("k").equals(kind.name()) || !t.getString("o").equals(o)) continue;
            boolean same = switch (kind) {
                case EAT, LIGHT -> t.getLong("d") == day;                    // a day's suppers together
                case BUILD, FIRM -> t.getString("p").equals(place);
                case MADE, HAVE -> t.getLong("d") == day && t.getString("i").equals(i) && t.getString("w").equals(name);
            };
            if (!same) continue;
            t.putInt("n", t.getInt("n") + n);
            t.putLong("d", day);
            if (!name.isEmpty() && !(", " + t.getString("w") + ",").contains(", " + name + ",")) {
                String was = t.getString("w");
                if (was.split(", ").length < 12) t.putString("w", was.isEmpty() ? name : was + ", " + name);
                if (who != null && !t.getBoolean("t")) t.putUUID("u", who.getUUID());
            }
            return;
        }
        CompoundTag t = new CompoundTag();
        t.putString("k", kind.name());
        t.putString("o", o);
        t.putString("i", i);
        t.putInt("n", n);
        t.putString("w", name);
        if (who != null) t.putUUID("u", who.getUUID());
        t.putString("p", place);
        t.putLong("d", day);
        t.putLong("g", now);
        tales.add(t);
        // The oldest told ones go first; then the oldest.
        while (tales.size() > TALES) {
            int drop = 0;
            for (int j = 0; j < tales.size() - 1; j++) if (tales.getCompound(j).getBoolean("t")) { drop = j; break; }
            tales.remove(drop);
        }
    }

    /** The Jobs page's lines, the latest first: "Your raw iron: an iron helmet, on Rowan's head." Empty for none. */
    static List<String> lines(UUID player, UUID town, int most) {
        List<String> out = new ArrayList<>();
        CompoundTag t = Belonging.peekTown(player, town);
        if (t == null || !t.contains("became")) return out;
        ListTag tales = t.getCompound("became").getList("tales", Tag.TAG_COMPOUND);
        for (int j = tales.size() - 1; j >= 0 && out.size() < most; j--) {
            CompoundTag x = tales.getCompound(j);
            Kind k = kind(x);
            if (k == null) continue;
            Item o = item(x.getString("o"), Items.AIR), i = item(x.getString("i"), Items.AIR);
            if (o == Items.AIR || i == Items.AIR) continue;
            int n = x.getInt("n");
            String who = names(x.getString("w")), made = n <= 1 ? one(i) : Goods.words(new ItemStack(i), n);
            out.add("Your " + bare(o) + ": " + switch (k) {
                case EAT -> (i == o ? "" : made + ", ") + "eaten by " + who;
                case BUILD -> n + " into the " + x.getString("p");
                case MADE -> made + (who.isEmpty() ? "" : ", made by " + who);
                case HAVE -> (i == o ? "" : made + ", ") + "with " + who + " now";
                case LIGHT -> n + (n == 1 ? " torch" : " torches") + " down the mine with " + who;
                case FIRM -> "sold on to " + x.getString("p");
            } + ".");
        }
        return out;
    }

    @Nullable
    private static Kind kind(CompoundTag t) {
        try {
            return Kind.valueOf(t.getString("k"));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** "Dale, Sam and 3 others". */
    private static String names(String w) {
        if (w.isEmpty()) return "";
        String[] all = w.split(", ");
        List<String> l = new ArrayList<>();
        for (int i = 0; i < Math.min(3, all.length); i++) l.add(all[i]);
        if (all.length > 3) l.add((all.length - 3) + (all.length == 4 ? " other" : " others"));
        return WorkWorth.and(l);
    }

    // ------------------------------------------------------------------ told

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 60 != 29) return;
        CompoundTag me = Belonging.peek(p.getUUID());
        if (me == null) return;
        tell(p.serverLevel(), p, me, false);
    }

    /** A word about it from somebody by, if there is one to be had and it is a while since the last. What was said, or "". */
    private static String tell(ServerLevel level, ServerPlayer p, CompoundTag me, boolean now) {
        long t = level.getGameTime();
        Long last = HEARD.get(p.getUUID());
        if (!now && last != null && t - last < EVERY && t >= last) return "";
        CompoundTag towns = me.getCompound("towns");
        for (String town : towns.getAllKeys()) {
            CompoundTag b = towns.getCompound(town).getCompound("became");
            ListTag tales = b.getList("tales", Tag.TAG_COMPOUND);
            for (int j = tales.size() - 1; j >= 0; j--) {
                CompoundTag x = tales.getCompound(j);
                Kind k = kind(x);
                if (k == null || x.getBoolean("t") || !now && t - x.getLong("g") < 200 && t >= x.getLong("g")) continue;
                UUID who = x.hasUUID("u") ? x.getUUID("u") : null;
                VillageFolkEntity self = null, other = null;
                for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(SELF_NEAR, 5, SELF_NEAR),
                        f -> !f.isBaby() && !f.isSleeping() && f.getTarget() == null && f.ownerId() != null && town.equals(f.ownerId().toString()) && Witness.sees(f, p))) {
                    if (f.persona().affinity(p.getUUID()) < 0) continue;  // no favours from somebody it has fallen out with
                    if (f.getUUID().equals(who)) self = f;
                    else if (f.distanceToSqr(p) < OTHER_NEAR * OTHER_NEAR && (other == null || f.distanceToSqr(p) < other.distanceToSqr(p))) other = f;
                }
                // Hearsay only now and then, so that whoever it came to has first go at it.
                VillageFolkEntity by = self != null ? self : other != null && (now || other.getRandom().nextInt(6) == 0) ? other : null;
                if (by == null) continue;
                String said = said(by, x, k, self != null);
                if (said.isEmpty()) continue;
                x.putBoolean("t", true);
                Belonging.dirty();
                HEARD.put(p.getUUID(), t);
                by.getLookControl().setLookAt(p);
                FolkTalk.speak(by, said);
                return by.displayNameCap() + ": " + said;
            }
        }
        return "";
    }

    /**
     * What is said. {O} what was brought in, {F} what was eaten of it, {T} what it is now, {W} who has it, {P} the building or the
     * firm; {that}, {it}, {is}, {has} and {was} go by whether what was brought is one thing or several ("that coal", "those logs").
     */
    private static final Map<Kind, String[]> SELF = Map.of(
        Kind.EAT, new String[]{ "Had {F} for supper. No complaints.", "I ate {F}. I've had worse.", "{F} got me through the afternoon.",
            "I was down to crusts. Then there {was} {F}.", "{F} went down very well. Too well. I had seconds.", "I ate properly for once. {F}. Thank you.",
            "I'd like it known I left some of {F} for the others. A bit." },
        Kind.BUILD, new String[]{ "I put your {O} into the {P}. Good stuff.", "See the {P}? I've used your {O} on it.", "{that} {was} your {O} I drew for the {P}. Saved me a wait.",
            "I'd still be stood about if you hadn't brought {that} {O} in. In the {P} now.", "None of your {O} sat about. Straight into the {P}.",
            "If the {P} falls down it's my work, not your {O}." },
        Kind.MADE, new String[]{ "Your {O} came up nicely. I got {T} out of {it}.", "I made {T} out of your {O}. Didn't waste any.", "{that} {O} you brought in? {T}, now.",
            "Good {O}, {that}. I've made {T} with {it}.", "I'd an order for {T} and nothing to make it from. Then you brought {O}.", "Your {O}{has} been over my bench. Went out as {T}." },
        Kind.HAVE, new String[]{ "Got {T} at last. {that} {was} your {O}.", "I've wanted {T} for weeks. Then you came in with {O}.", "This is new. {T}, out of your {O}.",
            "I'm told I've you to thank for this. {T}, and it's your {O}.", "They gave me {T}. Your {O}, the stores said.", "My old one was in a state. This is {T} out of your {O}. Much better." },
        Kind.LIGHT, new String[]{ "I can see where I'm putting my feet, thanks to your {O}.", "Your {O}{is} lighting my end of the mine.", "A fair torch, your {O}. I've a pack full.",
            "Your {O} went for torches. I took mine down this morning.", "No walking into walls today. Your {O} did that.", "It's black as pitch down there without your {O}." },
        Kind.FIRM, new String[]{ "We had your {O} at {P}. {it} won't last long.", "Your {O} came to us at {P}. Paid for, before you ask.", "{P} has your {O} now. I'll be busy.",
            "I was sent out for {O} and the stores had yours. Lucky.", "Your {O}{is} on the shelf at {P} already.", "{that} {O} of yours will keep {P} open another day." });

    private static final Map<Kind, String[]> OTHER = Map.of(
        Kind.EAT, new String[]{ "{W} had {F} for supper.", "{F} lasted about as long as it took {W} to sit down.", "{W} says {F} {was} the best thing on the plate. Nothing else was on it.",
            "{W} has been at {F}. Quieter for it, too.", "{F} didn't go to waste. {W} saw to that.", "You kept {W} fed today. {F}, if you're wondering." },
        Kind.BUILD, new String[]{ "Some of that {P} is your {O}, you know.", "They've used your {O} on the {P}.", "The {P} is further on than it was. Your {O} did that.",
            "{W} has been putting your {O} into the {P}.", "I walked past the {P}. Your {O} looked well on it.", "They were short for the {P} till your {O} came in." },
        Kind.MADE, new String[]{ "{W} made {T} out of your {O}.", "You wouldn't know your {O} now. {W} made {T} of {it}.", "{W} had your {O} on the bench. {T}, now.",
            "{that} {O} of yours went to {W} and came out as {T}.", "Ask {W} to show you what came of your {O}. {T}.", "{W} doesn't say much, but your {O} made {T}." },
        Kind.HAVE, new String[]{ "{W} has {T} out of your {O}.", "Seen what {W} has? {T}. All your {O}.", "{W} has been showing everybody. {T}, out of your {O}.",
            "Your {O} ended up with {W}. {T}.", "{W} won't put it down. {T}, made of your {O}.", "Somebody finally gave {W} {T}. Your {O} did that." },
        Kind.LIGHT, new String[]{ "{W} is down the mine with your {O} for a light.", "Your {O} went for torches. {W} has them.", "There's light down the mine off your {O}.",
            "The miners were cursing the dark till your {O} came in.", "{W} took your {O} down as torches this morning.", "It's your {O} burning down there, if anybody asks." },
        Kind.FIRM, new String[]{ "{P} bought your {O}. Nobody else got a look in.", "Your {O} went to {P}.", "{P} had your {O} before I'd got my hand up.",
            "{W} was in for {P} and left with your {O}.", "I'd have had some of {that} {O}, but {P} got there first.", "{P} has your {O}. Paid for and all." });

    /** The thing itself, just as the player brought it in: a sword sold to the stores and now on somebody's belt. */
    private static final String[] SELF_SAME = { "Got {T} at last. One of yours, they tell me.", "I've wanted {T} for weeks. Then you handed one in.", "Recognise this? {T}. It was yours.",
        "The stores gave me {T}. Your doing, I hear.", "My old one was in a state. This is one you brought in. Much better.", "I'm looking after it, before you ask. {T}, one of yours." };
    private static final String[] OTHER_SAME = { "{W} has {T} you brought in.", "Seen what {W} has? {T}. One of yours.", "{W} has been showing everybody {T}. One of yours, isn't it?",
        "Something you brought in ended up with {W}. {T}.", "{W} won't put it down. {T} you handed in.", "Somebody finally gave {W} {T}. You did, more or less." };

    private static String[] linesFor(Kind k, boolean self, boolean same) {
        return k == Kind.HAVE && same ? self ? SELF_SAME : OTHER_SAME : (self ? SELF : OTHER).get(k);
    }

    private static String said(VillageFolkEntity by, CompoundTag x, Kind k, boolean self) {
        Item o = item(x.getString("o"), Items.AIR), i = item(x.getString("i"), Items.AIR);
        if (o == Items.AIR || i == Items.AIR) return "";
        String who = x.getString("w"), one = who.isEmpty() ? "" : who.split(", ")[0];
        String[] of = linesFor(k, self, o == i);
        int from = by.getRandom().nextInt(of.length);
        for (int j = 0; j < of.length; j++) {
            String out = fill(of[(from + j) % of.length], k, o, i, one, x.getString("p"));
            if (!out.isEmpty()) return out;
        }
        return "";
    }

    /** A line with its words put in; "" if there is nobody to name in it, or it would say "your torches went for torches". */
    private static String fill(String line, Kind k, Item o, Item i, String who, String place) {
        if (who.isEmpty() && line.contains("{W}") || k == Kind.LIGHT && o == i && line.contains("torch")) return "";
        boolean many = many(k == Kind.EAT ? i : o);
        StringBuilder b = new StringBuilder();
        for (int c = 0; c < line.length(); c++) {
            int end = line.charAt(c) == '{' ? line.indexOf('}', c) : -1;
            if (end < 0) { b.append(line.charAt(c)); continue; }
            String w = switch (line.substring(c + 1, end)) {
                case "O" -> bare(o);
                case "F" -> o == i ? "your " + bare(o) : "the " + bare(i) + " from your " + bare(o);
                case "T" -> one(i);
                case "W" -> who;
                case "P" -> place;
                case "that" -> many ? "those" : "that";
                case "it" -> many ? sentence(b) ? "they" : "them" : "it";
                case "is" -> many ? " are" : "'s";
                case "has" -> many ? " have" : "'s";
                case "was" -> many ? "were" : "was";
                default -> "";
            };
            b.append(sentence(b) && !w.isEmpty() ? Character.toUpperCase(w.charAt(0)) + w.substring(1) : w);
            c = end;
        }
        return b.toString();
    }

    /** Is a sentence about to begin? */
    private static boolean sentence(StringBuilder b) {
        int n = b.length();
        return n == 0 || n >= 2 && b.charAt(n - 1) == ' ' && ".?!".indexOf(b.charAt(n - 2)) >= 0;
    }

    // ------------------------------------------------------------------ small things

    /** What a thing is called with no number to it: "carrots", "raw iron", "oak logs". */
    static String bare(Item it) {
        if (it == Items.BREAD) return "bread";
        String s = Goods.words(new ItemStack(it), 2);
        return s.startsWith("2 ") ? s.substring(2) : s.startsWith("two ") ? s.substring(4) : Goods.name(new ItemStack(it)).toLowerCase(Locale.ROOT);
    }

    /** Is it spoken of as several ("oak logs"), or as one stuff ("coal")? */
    private static boolean many(Item it) {
        return !bare(it).equalsIgnoreCase(Goods.name(new ItemStack(it)));
    }

    /** One of it: "an iron helmet", "a pair of iron boots", "some bread". */
    static String one(Item it) {
        if (it instanceof ArmorItem a && (a.getType() == ArmorItem.Type.LEGGINGS || a.getType() == ArmorItem.Type.BOOTS)) return "a pair of " + Goods.name(new ItemStack(it)).toLowerCase(Locale.ROOT);
        String s = Goods.words(new ItemStack(it), 1);
        return s.startsWith("1 ") ? "some " + s.substring(2) : s;
    }

    private static ListTag list(CompoundTag t, String key) {
        if (!t.contains(key, Tag.TAG_LIST)) t.put(key, new ListTag());
        return t.getList(key, Tag.TAG_COMPOUND);
    }

    private static String id(Item it) {
        return BuiltInRegistries.ITEM.getKey(it).toString();
    }

    private static Item item(String id, Item or) {
        ResourceLocation k = ResourceLocation.tryParse(id);
        return k == null || !BuiltInRegistries.ITEM.containsKey(k) ? or : BuiltInRegistries.ITEM.get(k);
    }

    // ------------------------------------------------------------------ for the tests

    public static void broughtForTests(ServerPlayer p, UUID town, ItemStack st) {
        brought(p, town, st);
    }

    /** This folk takes this out of the stores, as on its own round. */
    public static boolean takeForTests(ServerLevel level, Villages.Village v, VillageFolkEntity f, Item it, int n) {
        int d = Accounts.enter(f);
        try {
            return TownWork.take(level, v, s -> s.is(it), n);
        } finally {
            Accounts.leave(d);
        }
    }

    public static List<String> linesForTests(UUID player, UUID town) {
        return lines(player, town, TALES);
    }

    /** What is still followed of this player's in this town's stores: "minecraft:iron_ingot" to how many. */
    public static Map<String, Integer> lotsForTests(UUID player, UUID town) {
        Map<String, Integer> out = new HashMap<>();
        ListTag lots = list(Belonging.sub(Belonging.town(player, town), "became"), "lots");
        for (int j = 0; j < lots.size(); j++) out.merge(lots.getCompound(j).getString("i"), lots.getCompound(j).getInt("n"), Integer::sum);
        return out;
    }

    public static String tellForTests(ServerLevel level, ServerPlayer p) {
        CompoundTag me = Belonging.peek(p.getUUID());
        return me == null ? "" : tell(level, p, me, true);
    }

    /** Every line there is for goods of this kind come to this, filled in: for reading over. */
    public static List<String> allLinesForTests(Item origin, Item made, String who, String place) {
        List<String> out = new ArrayList<>();
        for (Kind k : Kind.values()) for (boolean self : new boolean[]{ true, false }) for (String s : linesFor(k, self, origin == made)) {
            String x = fill(s, k, origin, made, who, place);
            if (!x.isEmpty()) out.add(k + (self ? " self: " : " other: ") + x);
        }
        return out;
    }
}
