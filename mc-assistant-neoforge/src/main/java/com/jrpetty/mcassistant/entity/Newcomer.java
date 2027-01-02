package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * [belong94] A player come to a town that is there already, and how it takes them in.
 *
 * <p>Out in the wild they are told of the nearest town and pointed to it, not only that they could start one of their own. On
 * their second visit or so, still not on the book, somebody asks if they're stopping, and where to sign. When they do sign,
 * whoever has the desk says so by name, and two or three about the place come over and say who they are: a start on being
 * known. And when the town comes to think more of them, or less, they hear of it.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Newcomer {

    private Newcomer() {}

    /** How far off a town is worth telling of (blocks); how near the folk are who take notice; how many come over. */
    static final int FAR = 6000, NEAR = 24, COME = 3;
    /** How often a town asks a player if they're stopping. */
    static final int ASKS = 3;

    // ------------------------------------------------------------------ the nearest town

    @Nullable
    public static Villages.Village nearest(ServerPlayer p) {
        return Villages.nearest(p.serverLevel(), p.blockPosition(), FAR);
    }

    /** "340 blocks north-east". */
    static String way(ServerPlayer p, Villages.Village v) {
        BlockPos from = p.blockPosition(), to = v.centre();
        int d = (int) Math.sqrt(Math.pow(from.getX() - to.getX(), 2) + Math.pow(from.getZ() - to.getZ(), 2));
        return d + " blocks " + Founding.bearing(from, to);
    }

    /** The life page out in the wild: the nearest town, and an arrow to it. */
    static void wildRow(ServerPlayer p, LifePage page) {
        Villages.Village v = nearest(p);
        if (v == null) return;
        page.heading("Join a town");
        page.row(new ItemStack(Items.COMPASS), Villages.name(v.id()) + ", " + way(p, v), capital(Villages.ageOf(v.id()).label) + ", " + Villages.headcount(v.id())
                + " folk. There's work, a bed and a say for anybody who turns up.", "")
            .button("Show me the way", "totown", null).primary();
    }

    // ------------------------------------------------------------------ taken in

    private static final String[] DESK = {
        "That's you written in, %s. You live here now. Mind the ink.", "%s. Got it. Welcome to %t.",
        "There. %s, of %t. It looks well enough on the page.", "Signed and dry. You're one of ours now, %s.",
        "Another name in the book. We'd run out of ways to spell the old ones. Welcome, %s.", "Welcome to %t, %s. If anybody asks, you live here.",
        "That's official, %s. The kettle's on somewhere, I should think." };
    private static final String[] HELLO = {
        "New, are you? I'm %n%j.", "I'm %n%j. You'll get used to us.", "%n%j. Good to have you, %s.",
        "You've signed, then. I'm %n%j. Shout if you're stuck.", "%s, is it? %n%j. We're a decent lot, mostly.",
        "I'm %n%j. There's always work going, if you're after it.", "Heard you're stopping. %n%j. Glad of it.",
        "%n%j. Don't mind the stares, it's only that you're new." };
    private static final String[] ASK = {
        "You again. Stopping this time? The town's book is at the Town Hall. Costs nothing to sign.",
        "Thinking of living here? Sign the book at the Town Hall and it's done.",
        "If you're after a bed and a bit of work, get your name in the book. Town Hall.",
        "We could use another pair of hands. There's a book at the Town Hall, if you're minded.",
        "Passing through, or stopping? Town Hall's where you'd sign.",
        "You've the look of somebody without a town. We've one. The book's at the Town Hall." };

    private static List<VillageFolkEntity> about(ServerLevel level, ServerPlayer p, UUID village) {
        List<VillageFolkEntity> l = new ArrayList<>(level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(NEAR),
            f -> f.isAlive() && !f.isBaby() && !f.isSleeping() && !f.isShowcase() && village.equals(f.ownerId()) && f.persona().rolled()));
        l.sort(Comparator.comparingDouble(f -> f.distanceToSqr(p)));
        return l;
    }

    private static String fill(String line, ServerPlayer p, UUID village, VillageFolkEntity f) {
        String job = f.stationTask() == AssistantEntity.StationTask.NONE ? "" : f.stationTask().title.toLowerCase(java.util.Locale.ROOT);
        return line.replace("%s", Belonging.first(p)).replace("%t", Villages.name(village)).replace("%n", f.displayNameCap())
            .replace("%j", job.isEmpty() ? "" : ", " + job);
    }

    /** The book signed (Belonging.register): said at the desk, and a few come over to say who they are. */
    static int joined(ServerLevel level, ServerPlayer p, Villages.Village v) {
        UUID id = v.id();
        List<VillageFolkEntity> l = about(level, p, id);
        if (l.isEmpty()) return 0;
        String name = p.getGameProfile().getName();
        RandomSource r = level.getRandom();
        VillageFolkEntity desk = l.get(0);
        for (VillageFolkEntity f : l) if (f.getUUID().equals(Villages.elder(id)) || Council.members(id).contains(f)) { desk = f; break; }
        FolkTalk.speak(desk, fill(FolkTalk.pick(r, DESK), p, id, desk));
        met(desk, p, name, 4);
        int n = 0;
        for (VillageFolkEntity f : l) {
            if (f == desk) continue;
            if (n >= COME) break;
            f.getLookControl().setLookAt(p, 30, 30);
            if (f.distanceToSqr(p) > 9) f.getNavigation().moveTo(p, 0.8);
            f.sayLater(fill(HELLO[(r.nextInt(HELLO.length) + n) % HELLO.length], p, id, f), 60 + n * 70);
            met(f, p, name, 4);
            n++;
        }
        Standing.stir(id, p.getUUID());
        return n + 1;
    }

    private static void met(VillageFolkEntity f, ServerPlayer p, String name, int warmth) {
        f.persona().feelFor(p.getUUID(), name, warmth);
        Witness.dealt(f, p, Witness.Kind.TALKED, "");
        f.persona().remember(p.level().getDayTime() / 24000L, "I said hello to " + Belonging.first(p) + ", new in town", 2);
    }

    /** Come back to a town whose book they haven't signed (FolkEvents, on walking in): asked if they're stopping, three times in all. */
    public static boolean visiting(ServerPlayer p, UUID village) {
        if (Belonging.registered(village, p.getUUID()) || !Belonging.arrived(p.getUUID(), village)) return false;
        ServerLevel level = p.serverLevel();
        long day = level.getDayTime() / 24000L;
        if (Laws.banished(village, p.getUUID(), day)) return false;
        CompoundTag t = Belonging.town(p.getUUID(), village);
        if (t.getInt("asks") >= ASKS || t.contains("askDay") && t.getLong("askDay") == day) return false;
        List<VillageFolkEntity> l = about(level, p, village);
        if (l.isEmpty()) return false;
        t.putInt("asks", t.getInt("asks") + 1);
        t.putLong("askDay", day);
        Belonging.dirty();
        FolkTalk.speak(l.get(0), FolkTalk.pick(level.getRandom(), ASK));
        met(l.get(0), p, p.getGameProfile().getName(), 1);
        return true;
    }

    // ------------------------------------------------------------------ how they're thought of

    /** What the town calls them, looked at every five seconds: a change is told, up or down, and what it opens. */
    static String regard(ServerPlayer p, Villages.Village v) {
        UUID id = v.id(), me = p.getUUID();
        Standing.Title now = Standing.of(id, me, p.level().getGameTime()).title();
        CompoundTag t = Belonging.peekTown(me, id);
        if (t == null) return "";                                           // never arrived: nothing to change from
        int was = t.contains("title") ? t.getInt("title") : Math.min(now.ordinal(), Standing.Title.VISITOR.ordinal());
        if (was == now.ordinal() && t.contains("title")) return "";
        t.putInt("title", now.ordinal());
        Belonging.dirty();
        if (was == now.ordinal() || now == Standing.Title.STRANGER || now == Standing.Title.VISITOR && was == Standing.Title.STRANGER.ordinal()) return "";
        String town = Villages.name(id);
        boolean up = now.ordinal() > was;
        String said = up ? switch (now) {
            case FRIEND -> town + " counts you a friend now." + (Citizens.is(id, me) ? "" : " You could ask to be a citizen, at the Town Hall: a vote, and a tenth off at the shop.");
            case HONOURED -> town + " thinks a great deal of you: an honoured guest.";
            case HERO -> town + " calls you its hero.";
            case VISITOR -> town + " has got over it. You may come and go.";
            default -> "";
        } : switch (now) {
            case OUTCAST -> town + " wants nothing to do with you.";
            case UNWELCOME -> "You're not welcome in " + town + " just now.";
            default -> town + " has cooled on you: you're " + now.words + " now.";
        };
        if (!said.isEmpty()) p.sendSystemMessage(Component.literal(said).withStyle(up ? ChatFormatting.GREEN : ChatFormatting.RED));
        return said;
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 100 != 71 || p.isSpectator()) return;
        Villages.Village v = PlayerServices.townAt(p.serverLevel(), p.blockPosition());
        if (v != null) regard(p, v);
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Tests: the change in how they're thought of, told. */
    public static String regardForTests(ServerPlayer p, Villages.Village v) { return regard(p, v); }

    public static String wayForTests(ServerPlayer p, Villages.Village v) { return way(p, v); }
}
