package com.jrpetty.mcassistant.entity;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import com.jrpetty.mcassistant.McAssistantMod;

/**
 * [care105] What a folk sees when a player goes by: that they are on fire, hurt, starving or soaked, that they have something new and
 * fine about them, a horse, a dog, or that it is the middle of the night. A friend with food to spare hands some over to one who is hurt
 * or starving. One remark at a time and each only so often (fire and wounds aside, one a minute to a player), and the new things once in a
 * town (Manners' book). Looked at once in two seconds a player.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Noticing {

    private Noticing() {}

    static final double NEAR = 9.0;
    /** Who hands over its food. */
    static final int CARES = 8;

    /** "player/kind" -> the game time it was last remarked on. */
    private static final Map<String, Long> LAST = new ConcurrentHashMap<>();

    public static void resetForTests() {
        LAST.clear();
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 40 != 23 || p.isSpectator() || !p.isAlive() || p.isInvisible()) return;
        look(p.serverLevel(), p);
    }

    /** What there is to see, worst first: "" for nothing. */
    static String sight(ServerLevel level, ServerPlayer p) {
        if (p.isOnFire() && !p.fireImmune()) return "fire";
        if (p.getAbilities().instabuild) return "";
        if (p.getHealth() <= p.getMaxHealth() * 0.4F) return "hurt";
        if (p.getFoodData().getFoodLevel() <= 6) return "hungry";
        return "";
    }

    private static boolean due(ServerPlayer p, String kind, long now, long every) {
        Long l = LAST.get(p.getUUID() + "/" + kind);
        return l == null || now < l || now - l >= every;
    }

    private static void said(ServerPlayer p, String kind, long now) {
        if (LAST.size() > 2048) LAST.values().removeIf(l -> now - l > 72000L);
        LAST.put(p.getUUID() + "/" + kind, now);
    }

    static boolean look(ServerLevel level, ServerPlayer p) {
        long now = level.getGameTime();
        String sight = sight(level, p);
        if (sight.equals("fire") && due(p, "fire", now, 500)) {
            VillageFolkEntity f = by(level, p, 16, -100);
            if (f == null) return false;
            said(p, "fire", now);
            FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "You're on fire!", "Water! Get in the water!", "Fire! You! You're the fire!", "The well! Run!", "You're alight! Roll! Something!", "That's you burning! That's you!"));
            return true;
        }
        if ((sight.equals("hurt") || sight.equals("hungry")) && due(p, sight, now, sight.equals("hurt") ? 3600 : 9000)) {
            VillageFolkEntity f = by(level, p, NEAR, -10);
            if (f == null) return false;
            said(p, sight, now);
            said(p, "any", now);
            help(f, p, sight, true);
            return true;
        }
        if (!sight.isEmpty() || !due(p, "any", now, 1200)) return false;
        String[] what = remark(level, p, now);
        if (what == null) return false;
        VillageFolkEntity f = by(level, p, NEAR, 0);
        if (f == null) return false;
        String line = line(level, f, p, what);
        if (line == null) return false;
        said(p, what[0], now);
        said(p, "any", now);
        if (what[0].equals("new")) seen(f.ownerId(), p.getUUID(), what[1]);
        FolkTalk.speak(f, line);
        f.getLookControl().setLookAt(p, 30.0F, 30.0F);
        return true;
    }

    /** The nearest folk who can see them, is awake and about, and thinks no worse of them than that. */
    @Nullable
    private static VillageFolkEntity by(ServerLevel level, ServerPlayer p, double reach, int least) {
        VillageFolkEntity best = null;
        double bd = Double.MAX_VALUE;
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(reach, 4, reach))) {
            if (!f.isAlive() || f.isSleeping() || f.isShowcase() || f.ownerId() == null || f.talkPartner() != null || f.persona().affinity(p.getUUID()) < least) continue;
            double d = f.distanceToSqr(p) - Math.max(0, f.persona().affinity(p.getUUID())) / 2.0;         // a friend a little further off speaks first
            if (d < bd && f.hasLineOfSight(p)) { bd = d; best = f; }
        }
        return best;
    }

    /** Hurt or starving: told so, and fed by one who cares and has it to spare. Returns what was said. */
    static String help(VillageFolkEntity f, ServerPlayer p, String sight, boolean aloud) {
        RandomSource r = f.getRandom();
        String you = Belonging.first(p), said;
        boolean hurt = sight.equals("hurt");
        boolean cares = f.persona().affinity(p.getUUID()) >= CARES || PlayerFamily.isSpouse(f, p);
        String gave = cares && !f.isBaby() && p.getFoodData().needsFood() ? Callers.hand(f, p, Callers.foodOf(f)) : "";
        if (f.isBaby()) {
            said = hurt ? FolkTalk.pick(r, "You've got blood on you.", "Does that hurt?", "I'll get a grown-up.", "Are you going to die?", "Mum! Somebody's leaking!", "I had one like that on my knee.")
                : FolkTalk.pick(r, "Your tummy's talking.", "I can hear your belly.", "Didn't you have breakfast?", "You're wobbling.", "I had two dinners.", "You look like our cat did.");
        } else if (!gave.isEmpty()) {
            said = hurt ? FolkTalk.pick(r, "Look at the state of you. " + FolkTalk.cap(gave) + ". Eat.", "You're bleeding, " + you + ". Here, " + gave + ". Sit down.", "What did that? Never mind. Take " + gave + ".", "Here. " + FolkTalk.cap(gave) + ". You can thank me when you've some colour.",
                    "That wants seeing to. " + FolkTalk.cap(gave) + " first.", "I was saving that. Eat it.")
                : FolkTalk.pick(r, "When did you last eat? Here. " + FolkTalk.cap(gave) + ".", "I could hear your stomach from over there. Take " + gave + ".", "You're no use to anybody starved. " + FolkTalk.cap(gave) + ".", "Here, " + you + ". " + FolkTalk.cap(gave) + ". I'd only have sat on it.",
                    "Eat something. Eat this.", "I've " + gave + " going spare. I haven't, but eat it.");
            f.persona().feelFor(p.getUUID(), p.getName().getString(), 1);
            f.persona().remember(f.level().getDayTime() / 24000L, "I gave " + p.getName().getString() + " " + gave + " when they were " + (hurt ? "hurt" : "starving"), 3);
        } else {
            String healer = hurt ? infirmary(f, p) : "";
            said = hurt ? (healer.isEmpty() ? FolkTalk.pick(r, "You're hurt. Get something inside you and sit down.", "You want to get that seen to.", "You're dripping, " + you + ".", "That looks sore.", "Whatever it was, I hope it looks worse.", "Go and lie down before you fall down.")
                    : FolkTalk.pick(r, "You want the healer. " + healer, "That needs seeing to. " + healer, "Don't bleed here. " + healer, "Get that looked at, " + you + ". " + healer))
                : FolkTalk.pick(r, "You look half starved.", "Eat something, for pity's sake.", "When did you last sit down to a meal?", "I've seen more on a fishbone.", "There's food at the market. You look like you could use a market.", "You're swaying. That's hunger, that is.");
        }
        if (aloud) FolkTalk.speak(f, said);
        f.getLookControl().setLookAt(p, 30.0F, 30.0F);
        return said;
    }

    private static String infirmary(VillageFolkEntity f, Player p) {
        Guide.Place at = Guide.match(Guide.places(f, p), "the infirmary");
        return at == null ? "" : "It's " + Guide.direction(p.blockPosition(), at.at()) + " of here.";
    }

    // ------------------------------------------------------------------ the lighter things

    /** Something about them worth a word: {kind, which}. Null for nothing new. */
    @Nullable
    private static String[] remark(ServerLevel level, ServerPlayer p, long now) {
        Villages.Village v = PlayerServices.townAt(level, p.blockPosition());
        if (v == null) return null;
        Set<String> old = null;
        for (ItemStack s : List.of(p.getMainHandItem(), p.getItemBySlot(EquipmentSlot.HEAD), p.getItemBySlot(EquipmentSlot.CHEST), p.getItemBySlot(EquipmentSlot.LEGS), p.getItemBySlot(EquipmentSlot.FEET))) {
            String fine = fine(s);
            if (fine.isEmpty()) continue;
            if (old == null) old = Manners.set(Manners.book(v.id(), p.getUUID()), "fine");
            if (!old.contains(fine)) return new String[]{ "new", fine, s.getHoverName().getString().toLowerCase(java.util.Locale.ROOT) };
        }
        long t = level.getDayTime() % 24000L;
        if (p.getVehicle() instanceof AbstractHorse h && due(p, "horse", now, 60000)) return new String[]{ "horse", h.getType().getDescription().getString().toLowerCase(java.util.Locale.ROOT) };
        BlockPos at = p.blockPosition();
        if (level.isRainingAt(at.above()) && due(p, "wet", now, 30000)) return new String[]{ "wet", "" };
        if (t > 15500 && t < 22000 && level.canSeeSky(at) && due(p, "late", now, 40000)) return new String[]{ "late", "" };
        if (due(p, "pet", now, 60000)) {
            for (Entity e : level.getEntities(p, new AABB(at).inflate(5), e -> e instanceof TamableAnimal a && a.isTame() && p.getUUID().equals(a.getOwnerUUID()))) {
                return new String[]{ "pet", e instanceof Cat ? "cat" : e.getType().getDescription().getString().toLowerCase(java.util.Locale.ROOT), e.hasCustomName() ? e.getCustomName().getString() : "" };
            }
        }
        return null;
    }

    /** What makes a thing worth a look: "diamond", "netherite", "elytra", "trident", "mace"; "" for the everyday. */
    static String fine(ItemStack s) {
        if (s.isEmpty()) return "";
        String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        boolean worn = s.getItem() instanceof net.minecraft.world.item.ArmorItem;
        if (id.equals("elytra") || id.equals("trident") || id.equals("mace")) return id;
        if (!worn && !(s.getItem() instanceof net.minecraft.world.item.TieredItem)) return "";
        String kind = id.startsWith("diamond_") ? "diamond" : id.startsWith("netherite_") ? "netherite" : "";
        return kind.isEmpty() ? "" : kind + (worn ? "worn" : "held");
    }

    private static void seen(@Nullable UUID village, UUID player, String what) {
        if (village == null) return;
        Map<String, String> book = Manners.book(village, player);
        Set<String> s = new HashSet<>(Manners.set(book, "fine"));
        s.add(what);
        Manners.set(book, "fine", s);
        Manners.save(village, player, book);
    }

    @Nullable
    private static String line(ServerLevel level, VillageFolkEntity f, ServerPlayer p, String[] w) {
        RandomSource r = f.getRandom();
        String you = Belonging.first(p);
        boolean child = f.isBaby();
        return switch (w[0]) {
            case "new" -> w[1].equals("elytra") ? FolkTalk.pick(r, "Are those wings? Are they yours?", "What have you got on your back?", "You're not going to jump off something, are you?", "I saw a bird with a face go over. Was that you?", "Wings. Well. Some people walk.", "Do they flap?")
                : w[1].equals("trident") ? FolkTalk.pick(r, "That's a big fork.", "Who had that before you? No, don't tell me.", "Mind where you point it.", "You've been in the sea, then.", "Is it for fish or for people?", "My aunt had one like that. No, she didn't.")
                : w[1].equals("mace") ? FolkTalk.pick(r, "What's that for? Actually, don't show me.", "That'd crack a wall.", "I wouldn't want to carry it. I wouldn't want to meet it either.", "You've dropped a few things on purpose, I bet.", "Is that a hammer that's angry?", "Heavy, is it? It looks heavy.")
                : w[1].endsWith("worn") ? FolkTalk.pick(r, "Is that " + (w[1].startsWith("nether") ? "netherite" : "diamond") + "? On your actual body?", "Look at you, all " + (w[1].startsWith("nether") ? "black and grim" : "blue and shiny") + ".", "I could feed the street for a year on that " + w[2] + ".", "You'll be a target, in that.",
                    "Very smart, " + you + ". Can you sit down in it?", "Business is good, then.")
                : FolkTalk.pick(r, "That's a " + w[2] + ". A real one.", "Where did you get that " + w[2] + "? No, I can't afford to know.", "Can I hold it? No. Fair enough.", "I'd be frightened to use it.", "That'll last you.", "Nice " + w[2] + ". I'm not jealous. I'm a bit jealous.");
            case "horse" -> child ? FolkTalk.pick(r, "Can I have a go?", "What's its name?", "Does it bite?", "It's looking at me!", "I want one.", "It did a poo over there.")
                : FolkTalk.pick(r, "Fine animal, that.", "Mind the paving, it's just been laid.", "What do you call them?", "I'd fall off.", "Does it know where it's going, or do you?", "Good strong legs. The horse.");
            case "wet" -> child ? FolkTalk.pick(r, "You're all wet!", "Jump in that one!", "I'm not allowed out in it. I'm out in it.", "Do you like rain?", "Your hair's gone flat.", "I caught some in my mouth.")
                : FolkTalk.pick(r, "You'll catch your death.", "Get in out of it, " + you + ".", "Lovely weather. For soup.", "It was dry when I hung the washing out.", "You're soaked. So am I. There we are.", "Good for the wheat, they'll say. They always say that.");
            case "late" -> f.stationTask() == AssistantEntity.StationTask.GUARD ? FolkTalk.pick(r, "Late one, " + you + "?", "Only me and you up. And whatever's out there.", "Keep to the lamps.", "All quiet. Don't spoil it.", "Mind how you go. It's darker than it looks.", "Off to bed with you.")
                : FolkTalk.pick(r, "You're up late.", "Can't sleep either?", "I should be in bed. So should you.", "It's no time to be out. I know, I know. I'm out.", "Walk in the light, " + you + ".", "Nothing good's about at this hour. Present company, etcetera.");
            case "pet" -> {
                String n = w.length > 2 && !w[2].isEmpty() ? w[2] : "";
                yield child ? FolkTalk.pick(r, "Can I stroke it?", "It licked me!", "What's it called?", "I'm going to have ten.", "Is it friendly? I'm friendly.", "Does it do tricks?")
                    : !n.isEmpty() ? FolkTalk.pick(r, "Hello, " + n + ". And hello to you, too.", n + "'s looking well.", "Who's this? " + n + "? Suits it.", n + "'s better behaved than most of the council.", "There's " + n + ". Who's that with them?", "Good " + w[1] + ", " + n + ".")
                    : FolkTalk.pick(r, "That " + w[1] + " of yours is well fed.", "Has the " + w[1] + " got a name?", "Is the " + w[1] + " with you, or are you with the " + w[1] + "?", "Nice " + w[1] + ".", "It's got your eyes.", "Better company than most, a " + w[1] + ".");
            }
            default -> null;
        };
    }

    // ------------------------------------------------------------------ in a hello

    /** A hello to somebody in a bad way: that comes first, and it helps if it can. Once in a few minutes. Null if they look well. */
    @Nullable
    static String greeting(VillageFolkEntity f, Player p) {
        if (!(p instanceof ServerPlayer sp) || !(f.level() instanceof ServerLevel level)) return null;
        String missed = Callers.missed(f, sp);
        if (missed != null) return missed;
        String s = sight(level, sp);
        long now = level.getGameTime();
        if (!s.equals("hurt") && !s.equals("hungry") || f.persona().affinity(p.getUUID()) < -10 || !due(sp, s, now, 2400)) return null;
        said(sp, s, now);
        return help(f, sp, s, false);
    }

    // ------------------------------------------------------------------ for the tests

    public static boolean lookForTests(ServerLevel level, ServerPlayer p) {
        return look(level, p);
    }

    public static String helpForTests(VillageFolkEntity f, ServerPlayer p, String sight) {
        return help(f, p, sight, false);
    }
}
