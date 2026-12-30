package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import com.jrpetty.mcassistant.McAssistantMod;

/**
 * [care105] Folk who come to a player of their own accord, as they do to one another (Neighbourly).
 *
 * <ul>
 * <li><b>A housewarming.</b> The evening after a player has a house in a town, up to four who like them or live by call at the door with
 *     something for it, out of their own packs or bought out of their own purses.</li>
 * <li><b>A visit.</b> Now and then of an evening, or a weekend's afternoon, a friend knocks when the player is at home, and stops a while.
 *     If nobody comes to the door it goes home again, and says so next time.</li>
 * <li><b>A look in.</b> When a player has died near the town, a friend comes to find them once its own work is done, with something to eat.</li>
 * <li><b>A question.</b> A friend with something it can't decide (Advice) comes and asks.</li>
 * </ul>
 *
 * <p>Each is a {@link Meetings.Meeting} with a kind, so the walking, the waiting and the company are the meetings' own. Looked at once in
 * five seconds a player.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Callers {

    private Callers() {}

    /** How long one waits at a door (ticks). */
    static final int WAIT = 700;
    /** The evening, and a weekend's afternoon (day ticks). */
    static final int EVE = 12200, LATE = 13700, NOON = 6500, FIVE = 11000;
    /** Who calls: at a housewarming (or a neighbour on good terms), and any other day. */
    static final int KNOWS = 10, FRIEND = 20;
    static final int MOST = 4;

    /** Folk who knocked and found nobody in: "folk/player" -> the day. */
    private static final Map<String, Long> MISSED = new ConcurrentHashMap<>();
    static boolean soonForTests;

    public static void resetForTests() {
        MISSED.clear();
        soonForTests = false;
    }

    public static void soonForTests(boolean on) {
        soonForTests = on;
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 100 != 37 || p.isSpectator() || !p.isAlive()) return;
        Villages.Village v = PlayerServices.townAt(p.serverLevel(), p.blockPosition());
        if (v != null) beat(p.serverLevel(), p, v);
    }

    /** A death: the town nearest hears of it, and what did it. */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level)) return;
        Villages.Village v = null;
        double best = 400.0 * 400.0;
        for (Villages.Village one : Villages.every()) {
            if (!one.dim().equals(level.dimension())) continue;
            double d = one.centre().distSqr(p.blockPosition());
            if (d < best) { best = d; v = one; }
        }
        if (v == null) return;
        Map<String, String> book = Manners.book(v.id(), p.getUUID());
        book.put("died", level.getDayTime() + "," + what(e.getSource()));
        Manners.save(v.id(), p.getUUID(), book);
    }

    private static String what(DamageSource s) {
        if (s.getEntity() != null && !(s.getEntity() instanceof net.minecraft.world.entity.player.Player)) {
            return s.getEntity() instanceof AssistantEntity ? "" : s.getEntity().getType().getDescription().getString().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z ]", "");
        }
        return s.is(DamageTypeTags.IS_FALL) ? "fall" : s.is(DamageTypeTags.IS_FIRE) ? "fire" : s.is(DamageTypeTags.IS_DROWNING) ? "water" : "";
    }

    // ------------------------------------------------------------------ who is sent

    static void beat(ServerLevel level, ServerPlayer p, Villages.Village v) {
        if (Raids.underAlarm(v.id()) || Jail.held(p.getUUID())) return;
        long dt = level.getDayTime(), day = dt / 24000L;
        int t = (int) (dt % 24000L);
        if (t > LATE) return;
        UUID id = v.id();
        Map<String, String> book = Manners.book(id, p.getUUID());
        RandomSource r = p.getRandom();
        // Somebody comes to see how they are.
        String died = book.get("died");
        if (died != null) {
            long at = number(died.split(",")[0], -1);
            if (at < 0 || dt - at > 40000L || dt < at) {
                book.remove("died");
                Manners.save(id, p.getUUID(), book);
            } else if (dt - at > 500) {
                VillageFolkEntity f = pick(level, v, p, p.blockPosition(), FRIEND - 5, r);
                if (f != null) {
                    String[] parts = died.split(",");
                    send(f, p, "care", p.blockPosition(), dt, foodOf(f), parts.length > 1 ? parts[1] : "");
                    book.remove("died");
                    Manners.save(id, p.getUUID(), book);
                    return;
                }
            }
        }
        BlockPos house = Meetings.houseOf(level, id, p);
        if (house != null) {
            String key = Long.toString(house.asLong());
            if (!key.equals(book.get("hw"))) {
                book.put("hw", key);
                book.put("hwd", Long.toString(day + (t > EVE + 600 ? 1 : 0)));
                Manners.save(id, p.getUUID(), book);
            }
            boolean in = p.blockPosition().closerThan(house, 40);
            long due = number(book.get("hwd"), -1);
            if (due >= 0 && day >= due && t >= EVE && in) {
                // They come as their work is done (an early town works till nightfall), till there are enough of them or the evening is over;
                // if nobody could, there is always tomorrow.
                String[] sent = book.getOrDefault("hwn", "-1,0").split(",");
                long on = number(sent[0], -1);
                int n = sent.length > 1 ? (int) number(sent[1], 0) : 0;
                if (n > 0 && on != day || n >= MOST || day - due > 5) {
                    book.remove("hwd");
                    book.remove("hwn");
                    book.put("call", Long.toString(day));
                    Manners.save(id, p.getUUID(), book);
                    return;
                }
                int more = warming(level, v, p, house, MOST - n);
                if (more > 0) {
                    book.put("hwn", day + "," + (n + more));
                    Manners.save(id, p.getUUID(), book);
                }
                return;
            }
            boolean hour = t >= EVE && t < LATE - 400 || Calendar.isWeekend(day) && t >= NOON && t < FIVE;
            if (due < 0 && in && hour && day - number(book.get("call"), -9) >= 2 && (soonForTests || r.nextInt(8) == 0)) {
                VillageFolkEntity f = pick(level, v, p, house, FRIEND, r);
                if (f != null) {
                    book.put("call", Long.toString(day));
                    Manners.save(id, p.getUUID(), book);
                    send(f, p, "visit", Neighbourly.doorSpot(level, id, house), dt, "", "");
                    return;
                }
            }
        }
        // Somebody with something on their mind.
        if (day - number(book.get("asked"), -9) >= 3 && t > 1500 && (soonForTests || r.nextInt(20) == 0)) {
            VillageFolkEntity f = null;
            for (VillageFolkEntity one : friends(level, v, p, p.blockPosition(), Advice.TRUSTS, 48)) if (Advice.ponders(one, p)) { f = one; break; }
            if (f != null) {
                book.put("asked", Long.toString(day));
                Manners.save(id, p.getUUID(), book);
                send(f, p, "ask", p.blockPosition(), dt, "", "");
            }
        }
    }

    private static long number(@Nullable String s, long none) {
        try {
            return s == null ? none : Long.parseLong(s);
        } catch (NumberFormatException e) {
            return none;
        }
    }

    /** Free to come: its own time, awake and well, nothing agreed with anybody, and not already with the player. */
    static boolean free(VillageFolkEntity f) {
        return f.offWorkNow() && Neighbourly.free(f) && !Neighbourly.hasErrand(f) && !f.isSleeping() && !Meetings.busy(f) && f.persona().meeting == null
            && f.level().getDayTime() % 24000L < f.bedtimeTick() - 700;
    }

    /** Who of the town could come and thinks this well of them, the fondest first. */
    static List<VillageFolkEntity> friends(ServerLevel level, Villages.Village v, ServerPlayer p, BlockPos to, int least, int reach) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || !f.isAlive() || f.isBaby() || f.isShowcase() || f.isHired() || f.level() != level) continue;
            if (f.persona().affinity(p.getUUID()) < least || !f.blockPosition().closerThan(to, reach) || PlayerFamily.isSpouse(f, p)) continue;
            if (free(f)) out.add(f);
        }
        out.sort((a, b) -> Integer.compare(b.persona().affinity(p.getUUID()), a.persona().affinity(p.getUUID())));
        return out;
    }

    @Nullable
    private static VillageFolkEntity pick(ServerLevel level, Villages.Village v, ServerPlayer p, BlockPos to, int least, RandomSource r) {
        List<VillageFolkEntity> l = friends(level, v, p, to, least, 140);
        return l.isEmpty() ? null : l.get(r.nextInt(Math.min(5, l.size())));
    }

    static void send(VillageFolkEntity f, ServerPlayer p, String kind, BlockPos at, long when, String gift, String by) {
        boolean follows = kind.equals("care") || kind.equals("ask");
        Meetings.Meeting m = new Meetings.Meeting(p.getUUID(), p.getName().getString(), "at your house", at, when, follows, by);
        m.kind = kind;
        m.gift = gift;
        f.persona().meeting = m;
        if (f.peekJob() != null) f.clearQueue();
        f.brain("off to see " + p.getName().getString() + " (" + kind + ")");
    }

    /** The first evening in a house: those who like them, and the neighbours, who have not been yet; so many at most. Returns how many were sent. */
    static int warming(ServerLevel level, Villages.Village v, ServerPlayer p, BlockPos house, int most) {
        BlockPos door = Neighbourly.doorSpot(level, v.id(), house);
        List<VillageFolkEntity> l = new ArrayList<>(friends(level, v, p, house, KNOWS, 160));
        for (VillageFolkEntity f : friends(level, v, p, house, 0, 160)) {
            Homes.Home h = Homes.homeOf(v.id(), f.getUUID());
            if (!l.contains(f) && h != null && h.anchor.closerThan(house, Neighbourly.NEIGHBOUR)) l.add(f);
        }
        int n = 0;
        String been = "I called on " + p.getName().getString() + " at their new house";
        long today = level.getDayTime() / 24000L;
        for (VillageFolkEntity f : l) {
            if (n >= most) break;
            if (f.persona().memories().stream().anyMatch(m -> today - m.day() <= 6 && m.text().equals(been))) continue;
            ItemStack gift = Neighbourly.fromPack(f);
            if (gift.isEmpty()) gift = Neighbourly.buy(level, v, f);
            String brings = "";
            if (!gift.isEmpty()) {
                brings = id(gift);
                ItemStack left = f.insertGiven(gift.copy());
                if (!left.isEmpty()) {
                    Crafts.store(level, v, left);
                    brings = "";
                }
            }
            send(f, p, "warming", door, level.getDayTime() + 80L * n, brings, "");
            n++;
        }
        return n;
    }

    private static String id(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }

    /** Something to eat out of its own pack that it can spare: the item's id, or "". */
    static String foodOf(VillageFolkEntity f) {
        if (f.countFood() < 3) return "";
        for (ItemStack s : f.getInventoryItems()) {
            if (!s.isEmpty() && s.get(DataComponents.FOOD) != null && !Homes.isKeepsake(s) && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.SPIDER_EYE) && !s.is(Items.POISONOUS_POTATO)
                && !s.is(Items.WHEAT_SEEDS)) return id(s);
        }
        return "";
    }

    /** One of these out of its pack and into the player's hands (or at their feet). The thing's name, or "" if it has none by now. */
    static String hand(VillageFolkEntity f, ServerPlayer p, String gift) {
        if (gift.isEmpty()) return "";
        ResourceLocation key = ResourceLocation.tryParse(gift);
        Item it = key == null ? Items.AIR : BuiltInRegistries.ITEM.get(key);
        if (it == Items.AIR || f.removeMatching(s -> s.is(it) && !Homes.isKeepsake(s), 1) != 1) return "";
        ItemStack one = new ItemStack(it);
        String name = FolkTalk.article(one.getHoverName().getString().toLowerCase(java.util.Locale.ROOT));
        f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        if (!p.getInventory().add(one) && !one.isEmpty()) p.drop(one, false);
        return name;
    }

    // ------------------------------------------------------------------ at the door

    static String doing(Meetings.Meeting m) {
        return switch (m.kind) {
            case "care" -> "off to see how " + m.name + " is";
            case "ask" -> "looking for " + m.name + ", to ask something";
            default -> m.since >= 0 ? "at " + m.name + "'s door" : "off to call on " + m.name;
        };
    }

    /** Three knocks, and three more if nobody comes. */
    static void knock(ServerLevel level, VillageFolkEntity f, Meetings.Meeting m, long now) {
        if (m.called) return;
        if (m.knocks == 0 && m.kind.equals("visit") || m.knocks == 3 && now - m.since > 320) {
            FolkTalk.speak(f, m.knocks == 0 ? FolkTalk.pick(f.getRandom(), "It's only me.", "Anybody in?", "Hello? It's " + f.displayNameCap() + ".", "It's me. I was passing. Twice.", "Knock knock. No, really.", "Are you decent?")
                : FolkTalk.pick(f.getRandom(), "I can see a light on.", "I'll give it a minute.", "I know you're in. I think.", "Hello?", "I'm not selling anything.", "It's " + f.displayNameCap() + "! Still!"));
        }
        if (m.knocks < 3 || m.knocks < 6 && now - m.since > 320) {
            m.knocks++;
            level.playSound(null, f.blockPosition(), SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 1.0F, 0.7F + f.getRandom().nextFloat() * 0.1F);
            f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        }
    }

    /** Face to face: what it came for. */
    static String met(ServerLevel level, VillageFolkEntity f, Meetings.Meeting m, ServerPlayer p, long day) {
        RandomSource r = f.getRandom();
        String you = Belonging.first(p), said;
        UUID me = p.getUUID();
        String real = p.getName().getString();
        String gift = hand(f, p, m.gift);
        switch (m.kind) {
            case "care" -> {
                String by = m.by.equals("fall") ? FolkTalk.pick(r, "You fell, I heard. We've all done it. Not from that high.", "I heard about the fall. Did you bounce?")
                    : m.by.equals("fire") ? FolkTalk.pick(r, "They said you'd been on fire.", "You still smell of smoke, " + you + ".")
                    : m.by.equals("water") ? FolkTalk.pick(r, "They said you'd drowned. You look well on it.", "Under the water, they said. You're meant to come up.")
                    : !m.by.isEmpty() ? FolkTalk.pick(r, FolkTalk.cap(FolkTalk.article(m.by)) + ", they told me. Nasty things.", "I heard about you and the " + m.by + ".")
                    : FolkTalk.pick(r, "I heard what happened.", "They told me you'd had a bad time of it.", "I came as soon as I'd finished. Are you in one piece?");
                said = by + " " + (gift.isEmpty() ? FolkTalk.pick(r, "Are you all right?", "Sit down a minute.", "I just wanted to see you standing.", "Don't do it again.")
                    : FolkTalk.pick(r, "Here, I've brought you " + gift + ". Eat it while I'm looking.", "I've " + gift + " for you. Don't argue.", FolkTalk.cap(gift) + ". It's not much, but it's food.", "Take " + gift + ". You're the colour of paper."));
                f.persona().feelFor(me, real, 2);
                f.persona().remember(day, "I went to see how " + real + " was", 3);
                LifeLog.note(f, day, "Went to see how " + real + " was", null);
            }
            case "warming" -> {
                said = gift.isEmpty() ? FolkTalk.pick(r, "So this is it! I've come empty-handed, but I've come.", "I heard you'd a house. I wanted to see it with somebody in it.", "It's a good door. I've always said so.", "Welcome to the street, " + you + ".",
                        "I meant to bring something. I brought myself.", "Nice place. You've more sky than me.")
                    : FolkTalk.pick(r, "For the house: " + gift + ".", FolkTalk.cap(gift) + ", for the new place. Every house needs one.", "I've brought " + gift + ". It's what you do.", "Here, " + you + ". " + FolkTalk.cap(gift) + ". Now it's a home.",
                        "It isn't a house till somebody's brought you something. " + FolkTalk.cap(gift) + ".", "Don't get up. " + FolkTalk.cap(gift) + ", for the house.");
                f.persona().feelFor(me, real, 4);
                f.persona().remember(day, "I called on " + real + " at their new house", 4);
                LifeLog.note(f, day, "Called on " + real + " at their new house", null);
            }
            case "ask" -> {
                String q = Advice.ask(f, p);
                said = q == null ? FolkTalk.pick(r, "I had something to ask you. It's sorted itself out.", "Never mind. I've just answered it on the way.", "I came to ask you something and it's gone.") : q;
            }
            default -> {
                said = FolkTalk.pick(r, "There you are. I'd nothing to do, and I thought: " + you + ".", "I was just passing. I live the other way, but I was passing.", "Is it a bad time? I'll be quick. I'm never quick.", "I thought I'd come and see how the other half lives.",
                    "You weren't doing anything, were you?", "I fancied some company. You'll do.");
                f.persona().feelFor(me, real, 3);
                f.persona().remember(day, "I spent an hour at " + real + "'s house", 4);
                LifeLog.note(f, day, "Called on " + real + " at home", null);
            }
        }
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, f.getX(), f.getEyeY() + 0.4, f.getZ(), 3, 0.4, 0.3, 0.4, 0.0);
        if (f.ownerId() != null) Standing.stir(f.ownerId(), me);
        return said;
    }

    /** A word now and then while it stops: on the house, on itself. */
    static String company(VillageFolkEntity f, ServerPlayer p, RandomSource r) {
        String gossip = r.nextInt(3) == 0 ? FolkTalk.gossipFor(f, p) : null;
        if (gossip != null && !gossip.isBlank()) return gossip;
        return FolkTalk.pick(r, "It's warmer than mine.", "Did you do the roof yourself?", "I like what you've done. What have you done?", "You could get a table in there. A small one.", "Is that where you sleep? Very neat.", "Mine creaks. Does yours creak?",
            "It's quiet here. I could get used to it.", "I'd put a window there. Don't mind me.", "You can hear the whole street from here. I'd never get anything done.", "I should have brought something. I always think of it on the way back.");
    }

    /** It knocked, and nobody came. */
    static void nobodyIn(ServerLevel level, VillageFolkEntity f, Meetings.Meeting m) {
        if (m.since < 0 || m.called) return;
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "Not in, then.", "Another time.", "Out. At this hour.", "I'll tell people I tried.", "Well, the door was nice.", "Never mind."));
        MISSED.put(f.getUUID() + "/" + m.player, level.getDayTime() / 24000L);
    }

    /** "I called round. You were out." Said once. */
    @Nullable
    static String missed(VillageFolkEntity f, ServerPlayer p) {
        Long day = MISSED.remove(f.getUUID() + "/" + p.getUUID());
        if (day == null || f.level().getDayTime() / 24000L - day > 6) return null;
        return FolkTalk.pick(f.getRandom(), "I called round. You were out.", "I knocked at yours the other day. Your door and I had a good talk.", "You weren't in when I came. I'll try again when I've forgotten.", "I came to see you, " + Belonging.first(p) + ". Nobody home.",
            "I was at your door. You weren't. No matter.", "You missed me. I was very good company, too.");
    }

    // ------------------------------------------------------------------ for the tests

    /** Why one would not come just now, for a test that finds nobody on the way. */
    public static String whyForTests(VillageFolkEntity f, ServerPlayer p) {
        return f.displayNameCap() + ": likes " + f.persona().affinity(p.getUUID()) + ", off " + f.offWorkNow() + " " + f.offWorkWhy() + ", free " + Neighbourly.free(f) + ", errand " + Neighbourly.hasErrand(f)
            + ", asleep " + f.isSleeping() + ", busy " + Meetings.busy(f) + ", bed " + f.bedtimeTick() + ", doing " + f.hobbyNow() + ", at " + f.blockPosition().toShortString();
    }

    public static void beatForTests(ServerLevel level, ServerPlayer p) {
        Villages.Village v = PlayerServices.townAt(level, p.blockPosition());
        if (v != null) beat(level, p, v);
    }

    /** {kind, what it brings, "set" | "waiting" | "met"} or null. */
    @Nullable
    public static String[] callForTests(VillageFolkEntity f) {
        Meetings.Meeting m = f.persona().meeting;
        return m == null || m.kind.isEmpty() ? null : new String[]{ m.kind, m.gift, m.met ? "met" : m.since >= 0 ? "waiting" : "set" };
    }

    public static void diedForTests(ServerPlayer p, UUID village, long at, String what) {
        Map<String, String> book = Manners.book(village, p.getUUID());
        book.put("died", at + "," + what);
        Manners.save(village, p.getUUID(), book);
    }
}
