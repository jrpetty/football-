package com.jrpetty.mcassistant.entity;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import com.jrpetty.mcassistant.McAssistantMod;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

import com.jrpetty.mcassistant.village.TalkWords;
import com.jrpetty.mcassistant.village.TalkWords.Word;

/**
 * [talk104] "Tell Ada I'm sorry." A word given to one folk for another: carried on foot, said to their face when it finds them (straight
 * away if they cross, else after its work), and the answer brought back to the player. The one it was for feels it as they would from the
 * player, a little less for its coming second hand, and remembers who sent it. A folk will not carry a nasty message, nor anything to
 * somebody it does not speak to. Saved with the folk that carries it.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class PassItOn {

    private PassItOn() {}

    static final int MOST = 3;
    /** Days before it gives up looking. */
    static final int KEPT = 3;
    /** How long it goes looking in one day (ticks). */
    static final int LOOK = 1800;

    static final class Carried {
        final UUID to, from;
        final String toName, fromName, text;
        final Word word;
        final long day;
        /** Said; what came of it is waiting for the player. */
        boolean told;
        String how = "";
        /** [carry106] What it carries for them, out of the player's own hand: it is kept with the word, never in its pack (a pack is banked in the stores). */
        ItemStack goods = ItemStack.EMPTY;
        int looked;
        long lookDay = -1;

        Carried(UUID to, String toName, UUID from, String fromName, Word word, String text, long day) {
            this.to = to;
            this.toName = toName;
            this.from = from;
            this.fromName = fromName;
            this.word = word;
            this.text = text;
            this.day = day;
        }
    }

    /** Folk called after across the street: {who by (entity id), until when on their own clock}. */
    private static final java.util.Map<UUID, int[]> HAILED = new java.util.concurrent.ConcurrentHashMap<>();

    static void resetForTests() {
        HAILED.clear();
    }

    /** Called after across the street, once: it stops, if its time is its own, and lets the other come up. */
    static void hail(VillageFolkEntity f, VillageFolkEntity g) {
        if (HAILED.containsKey(g.getUUID()) || !g.isBaby() && !g.offWorkNow() || Meetings.busy(g)) return;
        HAILED.put(g.getUUID(), new int[]{ f.getId(), g.tickCount + 300 });
        String n = g.displayNameCap();
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), n + "! A word.", "Oi, " + n + "!", n + ", wait a moment.", n + "! Hold on, I've something to say.", "There you are, " + n + ".", n + "! Got a minute?"));
    }

    static void letGo(VillageFolkEntity g) {
        HAILED.remove(g.getUUID());
    }

    static ListTag save(List<Carried> l) {
        ListTag out = new ListTag();
        for (Carried c : l) {
            CompoundTag t = new CompoundTag();
            t.putUUID("To", c.to);
            t.putString("ToName", c.toName);
            t.putUUID("From", c.from);
            t.putString("FromName", c.fromName);
            t.putString("Word", c.word.name());
            t.putString("Text", c.text);
            t.putLong("Day", c.day);
            t.putBoolean("Told", c.told);
            t.putString("How", c.how);
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (!c.goods.isEmpty() && server != null) t.put("Goods", c.goods.save(server.registryAccess()));
            out.add(t);
        }
        return out;
    }

    static void load(ListTag from, List<Carried> l) {
        l.clear();
        for (Tag x : from) {
            CompoundTag t = (CompoundTag) x;
            if (!t.hasUUID("To") || !t.hasUUID("From")) continue;
            try {
                Carried c = new Carried(t.getUUID("To"), t.getString("ToName"), t.getUUID("From"), t.getString("FromName"), Word.valueOf(t.getString("Word")), t.getString("Text"), t.getLong("Day"));
                c.told = t.getBoolean("Told");
                c.how = t.getString("How");
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                if (t.contains("Goods") && server != null) c.goods = ItemStack.parseOptional(server.registryAccess(), t.getCompound("Goods"));
                l.add(c);
            } catch (IllegalArgumentException ignored) {
                // from a newer version
            }
        }
    }

    // ------------------------------------------------------------------ given

    @Nullable
    static String talk(VillageFolkEntity f, Player p, String text, @Nullable VillageFolkEntity to) {
        if (to == null) return null;
        TalkWords.Message m = TalkWords.message(text, to.displayNameCap());
        if (m == null) return null;
        RandomSource r = f.getRandom();
        String n = to.displayNameCap();
        if (MannersMath.read(m.text()).tone().bad()) return FolkTalk.pick(r, "I'm not saying that to anybody. Say it yourself.", "No. And I'd think twice before you did.", "I carry words, not stones.", "You can tell them that to their face, and good luck.",
            "I'll pretend I didn't hear that.", "Not from my mouth.");
        if (f.persona().affinity(p.getUUID()) <= -15) return FolkTalk.pick(r, "Do I look like the post?", "Tell them yourself.", "I don't run errands for you.");
        if (f.life().affinity(to.getUUID()) <= Social.RIVAL) return FolkTalk.pick(r, "I don't speak to " + n + ". Try somebody who does.", n + "? They'd not hear it from me. They'd not hear anything from me.", "You've picked the one person who won't.");
        if (to.distanceToSqr(f) < 7 * 7 && f.hasLineOfSight(to) && !to.isSleeping()) return FolkTalk.pick(r, "They're right there. You tell them.", n + " can hear you.", "I could, or you could turn round.", "Go on, they don't bite. Much.");
        if (m.word() == Word.GIFT && p.getMainHandItem().isEmpty()) return FolkTalk.pick(r, "Give them what? Your hand's empty.", "There's nothing there. I can carry nothing, but they'll not thank you.", "Hold it out, then.", "What, exactly?", "I'd need the thing.", "You've to have it in your hand first.");
        List<Carried> l = f.persona().carrying;
        int open = 0;
        for (Iterator<Carried> it = l.iterator(); it.hasNext(); ) {
            Carried c = it.next();
            if (c.told) continue;
            if (c.to.equals(to.getUUID()) && c.from.equals(p.getUUID()) && c.word == m.word() && c.goods.isEmpty()) it.remove();
            else open++;
        }
        if (open >= MOST) return FolkTalk.pick(r, "I've three of these to remember already. Ask somebody with a better head.", "My head's full. I'll forget one, and it'll be yours.", "Any more and I'll want a satchel.");
        long day = f.level().getDayTime() / 24000L;
        Carried now = new Carried(to.getUUID(), n, p.getUUID(), p.getName().getString(), m.word(), m.text(), day);
        l.add(now);
        if (m.word() == Word.GIFT) {
            ItemStack held = p.getMainHandItem();
            now.goods = held.split(m.text().equals("all") ? held.getCount() : 1);
            f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            String what = goods(now);
            return FolkTalk.pick(r, FolkTalk.cap(what) + ", for " + n + ". I'll see they get it.", "I'll take it to them. " + FolkTalk.cap(what) + ". I'll not drop it.", "For " + n + "? They'll wonder what they did.", "Give it here. I'll say who it's from.",
                "I'll put " + what + " in their own hand.", FolkTalk.cap(what) + " for " + n + ". Right.") + (f.isBaby() ? "" : f.onShift() && !f.offWorkNow() ? FolkTalk.pick(r, " When I'm done here.", " After work.", "") : "");
        }
        if (f.isBaby()) return FolkTalk.pick(r, "I'll run!", "I can do that. I'm very fast.", "Is it a secret?", "I'll say it exactly. What was it?", "Do I get anything?", "I know where they are!");
        boolean later = f.onShift() && !f.offWorkNow();
        String when = later ? FolkTalk.pick(r, " When I'm done here.", " After work.", "") : "";
        return switch (m.word()) {
            case SORRY -> FolkTalk.pick(r, "I'll tell them. It'd be better coming from you, but I'll tell them.", "I'll say it like you meant it.", "That can't have been easy. I'll see " + n + " hears it.", "All right. I'll pick my moment.") + when;
            case THANKS -> FolkTalk.pick(r, "They'll like that. I'll tell them.", "I'll see it gets there.", "Nice to be asked to carry something light.", "I'll pass it on. People don't, enough.") + when;
            case LOVE -> FolkTalk.pick(r, "Your love. To " + n + ". Right. I'll say it to the wall behind them.", "I'll tell them. I'll not do the voice.", "Well, well. I'll see they get it.", "I'm not blushing. I'll tell them.") + when;
            case COME -> FolkTalk.pick(r, "I'll send them your way.", "I'll tell " + n + " you're after them.", "I'll find them. Stay where you can be found.", "Consider it said.") + when;
            case HELLO -> FolkTalk.pick(r, "I'll say hello for you.", "Will do. " + n + " will be pleased. I think.", "I'll pass it on.", "Easily done.") + when;
            default -> FolkTalk.pick(r, "I'll tell them, word for word. Most of the words.", "\"" + FolkTalk.cap(m.text()) + ".\" Got it.", "I'll see that they hear it.", "Right. I'll say who it's from.") + when;
        };
    }

    // ------------------------------------------------------------------ carried

    /** Its errand of words, a beat of it (LifeTick.hold): said if they are by; else, in its own time, gone looking for. True while it is looking. */
    static boolean hold(ServerLevel level, VillageFolkEntity f) {
        int[] hail = HAILED.get(f.getUUID());                                    // somebody has called after it: it stops, and lets them come up
        if (hail != null) {
            if (f.tickCount < hail[1] && f.tickCount >= hail[1] - 400 && level.getEntity(hail[0]) instanceof VillageFolkEntity by && by.isAlive() && by.distanceToSqr(f) < 48 * 48) {
                f.getNavigation().stop();
                f.getLookControl().setLookAt(by, 30.0F, 30.0F);
                return true;
            }
            HAILED.remove(f.getUUID());
        }
        List<Carried> l = f.persona().carrying;
        if (l.isEmpty()) return false;
        long dt = level.getDayTime(), day = dt / 24000L;
        for (Carried c : l) {
            if (c.told) {
                report(level, f, c);
                if (c.how.isEmpty()) { l.remove(c); return false; }
                continue;
            }
            VillageFolkEntity g = level.getEntity(c.to) instanceof VillageFolkEntity o && o.isAlive() ? o : null;
            if (day - c.day > KEPT) {
                c.told = true;
                c.how = FolkTalk.pick(f.getRandom(), "I never did catch " + c.toName + ". Sorry. You'd best tell them yourself.", "I looked for " + c.toName + " for days. No luck.", c.toName + " and I kept missing each other. It didn't get said.");
                return false;
            }
            if (g == null || g.isSleeping()) continue;
            double d = g.distanceToSqr(f);
            if (d < 4.5 * 4.5 && f.hasLineOfSight(g)) {
                HAILED.remove(g.getUUID());
                tell(level, f, g, c);
                return false;
            }
            if (c.lookDay != day) { c.lookDay = day; c.looked = 0; }
            boolean own = f.isBaby() ? !Clock.night(level) : f.offWorkNow() && dt % 24000L < f.bedtimeTick() - 600;
            if (!own || c.looked > LOOK || d > 170 * 170 || Math.abs(g.getY() - f.getY()) > 14 || Raids.underAlarm(f.ownerId()) || Meetings.busy(f)) continue;
            c.looked += 4;
            f.hobbyNow = "looking for " + c.toName;
            f.lastLeisureTick = f.tickCount;
            int call = c.looked > 500 ? 44 : 20;                                 // [carry106] one out for a walk is never caught at a walk: it hurries, and calls from further off
            if (d < call * call) hail(f, g);
            if (f.getNavigation().isDone() || f.tickCount % 40 < 4) f.walkTo(g.blockPosition(), c.looked > 300 && d > 8 * 8 ? 1.25D : 1.0D);
            return true;
        }
        return false;
    }

    /** Said to them, face to face. */
    static void tell(ServerLevel level, VillageFolkEntity f, VillageFolkEntity g, Carried c) {
        RandomSource r = f.getRandom();
        long day = level.getDayTime() / 24000L;
        String who = level.getPlayerByUUID(c.from) instanceof ServerPlayer sp ? Belonging.first(sp) : c.fromName;
        f.getNavigation().stop();
        f.getLookControl().setLookAt(g, 30.0F, 30.0F);
        g.getLookControl().setLookAt(f, 30.0F, 30.0F);
        c.told = true;
        int was = g.persona().affinity(c.from);
        boolean sore = was <= -30;
        String said, back;
        String n = g.displayNameCap(), me = f.displayNameCap();
        switch (c.word) {
            case GIFT -> {
                String what = goods(c);
                int d = FolkTalk.giftWorth(g, c.goods);
                said = FolkTalk.pick(r, "This is for you. From " + who + ".", who + " sent you " + what + ".", "I've " + what + " for you. Not from me. " + who + ".", who + " says this is yours now.", "Hold your hand out. " + FolkTalk.cap(what) + ", from " + who + ".", "Delivery. " + who + " thought of you.");
                handed(level, g, c, who, day, d);
                back = d < 0 ? FolkTalk.pick(r, "Oh. Is it a joke?", "What did I do to them?", "Tell them... no, don't tell them anything.") : d >= 12 ? FolkTalk.pick(r, "For me? Oh, that's lovely.", "They remembered!", "Tell them I'm very, very pleased. Say it like that.")
                    : d >= 5 ? FolkTalk.pick(r, "That's kind. Tell them thank you.", "Well! I didn't get them anything.", "That's just what I needed. Say so, will you?") : FolkTalk.pick(r, "Oh. That's... thank you.", "I'll find a use for it.", "What's it for? Never mind. Thank them.");
                c.how = d < 0 ? FolkTalk.pick(r, "I gave " + n + " what you sent. I don't think it was the present you meant it to be.", n + " held it a long way off. Next time, ask me first.") : d >= 12 ? FolkTalk.pick(r, "You should have seen " + n + "'s face. They loved it.", n + " was so pleased they hugged me. It wasn't even from me.")
                    : d >= 5 ? FolkTalk.pick(r, n + " says thank you. They meant it.", "I gave it to " + n + ". They were pleased.") : FolkTalk.pick(r, n + " says thank you. They turned it over a few times first.", n + " has it. They're not sure what it's for.");
            }
            case SORRY -> {
                said = FolkTalk.pick(r, who + " says they're sorry.", who + " asked me to say sorry for them.", "I've to tell you " + who + " is sorry. I think they are.");
                g.persona().feelFor(c.from, c.fromName, was < 0 ? 4 : 1);
                back = was >= 0 ? FolkTalk.pick(r, "What for?", "There's nothing to be sorry about.", "I'd forgotten it. What was it?") : FolkTalk.pick(r, "Hm. Tell them I heard.", "They could have come themselves. But tell them thank you.", "Well. It's a start.");
                c.how = was >= 0 ? FolkTalk.pick(r, "I told " + n + " you were sorry. They'd no idea what for.", n + " says there's nothing to be sorry about.", "Told " + n + ". They'd forgotten it.")
                    : FolkTalk.pick(r, "I told " + n + " you were sorry. They went quiet, then they said it was a start.", n + " heard you out, through me. They've softened a bit.", "I said it to " + n + ". They'd sooner have had it from you, but it did some good.");
            }
            case THANKS -> {
                said = FolkTalk.pick(r, who + " says thank you.", who + " asked me to thank you.", "Thanks from " + who + ", with my own on top for nothing.");
                g.persona().feelFor(c.from, c.fromName, 2);
                back = FolkTalk.pick(r, "That's good of them.", "Oh! It was nothing. It was quite a lot, but it was nothing.", "Tell them any time.");
                c.how = FolkTalk.pick(r, n + " was pleased. They pretended they weren't.", "I thanked " + n + " for you. Any time, they said.", "Told " + n + ". They stood up straighter.");
            }
            case LOVE -> {
                boolean dear = was >= 55 || g.ownerId() != null && g.getUUID().equals(PlayerFamily.spouse(g.ownerId(), c.from));
                said = FolkTalk.pick(r, who + " sends their love.", "Love from " + who + ". I'm only the messenger.", "I've to give you " + who + "'s love. There. Given.");
                g.persona().feelFor(c.from, c.fromName, dear ? 3 : sore ? 0 : 1);
                back = sore ? FolkTalk.pick(r, "Do they.", "They can have it back.") : dear ? FolkTalk.pick(r, "Did they? What did they say? Exactly?", "Send mine back. No, I'll take it myself.") : FolkTalk.pick(r, "Oh. That's nice. Is it?", "Their love? We've spoken twice.");
                c.how = sore ? "I gave " + n + " your love. They gave it back." : dear ? FolkTalk.pick(r, n + " went pink. I left them to it.", "I gave " + n + " your love. They made me say it twice.") : n + " didn't know where to look. I didn't either.";
            }
            case COME -> {
                said = FolkTalk.pick(r, who + "'s asking for you.", who + " wants to see you.", "You're wanted. " + who + ".");
                if (was <= -15) {
                    back = FolkTalk.pick(r, "They know where I am.", "They can want.");
                    c.how = n + " says you know where to find them. I wouldn't.";
                } else {
                    Meetings.call(g, c.from, c.fromName, me);
                    back = FolkTalk.pick(r, "What about? Never mind, I'll go.", "Now? All right.", "I'll go and find them.");
                    c.how = FolkTalk.pick(r, n + "'s coming to find you.", "I told " + n + ". They'll be along when they're done.", n + " says they'll come over.");
                }
            }
            case HELLO -> {
                said = FolkTalk.pick(r, who + " says hello.", "Hello from " + who + ".", who + " was asking after you.");
                g.persona().feelFor(c.from, c.fromName, sore ? 0 : 1);
                back = sore ? FolkTalk.pick(r, "Hm.", "Do they.") : FolkTalk.pick(r, "Say hello back.", "That's nice. I was thinking of them.", "Tell them to come round.");
                c.how = sore ? "I said hello to " + n + " for you. They said, and I'm quoting, nothing." : FolkTalk.pick(r, n + " says hello back.", n + " says to come round some time.", "I said hello to " + n + ". They asked how you were. I said fine.");
            }
            default -> {
                String words = TalkWords.retold(c.text);
                said = FolkTalk.pick(r, who + " says ", "I've to tell you, from " + who + ": ", "Word from " + who + ": ") + words + ".";
                back = FolkTalk.pick(r, "Do they, now.", "Right. Thanks for telling me.", "I'll bear it in mind.", "Is that all of it?");
                c.how = FolkTalk.pick(r, "I told " + n + " what you said. They said they'd bear it in mind.", n + " has your message.", "Told " + n + ", word for word, near enough.");
                TalkWords.Fact fact = TalkWords.fact(c.text);
                if (fact != null) PlayerFacts.learn(g.persona().opinionOf(c.from, c.fromName), fact, day, me);
            }
        }
        if (c.word != Word.GIFT) g.persona().remember(day, c.fromName + " sent me word by " + me, c.word == Word.SORRY || c.word == Word.THANKS ? 3 : 2);
        FolkTalk.speak(f, said);
        g.sayLater(back, 45);
        Friends.chatted(f, g, 1);
        report(level, f, c);
    }

    /** The answer brought back, if the player is by: said aloud, and that is the end of it ({@code how} emptied). */
    private static void report(ServerLevel level, VillageFolkEntity f, Carried c) {
        if (level.getPlayerByUUID(c.from) instanceof ServerPlayer p && p.distanceToSqr(f) < 9 * 9 && f.talkPartner() == null && f.tickCount % 40 < 4 && f.hasLineOfSight(p)
                && (level.getEntity(c.to) == null || level.getEntity(c.to).distanceToSqr(f) > 6 * 6)) {
            f.getLookControl().setLookAt(p, 30.0F, 30.0F);
            FolkTalk.speak(f, c.how);
            giveBack(p, c);
            c.how = "";
        }
    }

    /** Spoken to by the one who sent it: what came of it first of all. Null if there is nothing to tell. */
    @Nullable
    static String greeting(VillageFolkEntity f, Player p) {
        Iterator<Carried> it = f.persona().carrying.iterator();
        while (it.hasNext()) {
            Carried c = it.next();
            if (!c.told || !c.from.equals(p.getUUID())) continue;
            it.remove();
            giveBack(p, c);
            if (!c.how.isEmpty()) return c.how;
        }
        return null;
    }

    // ------------------------------------------------------------------ [carry106] a gift by somebody else's hand

    static String goods(Carried c) {
        return c.goods.getCount() > 1 ? Bench.words(c.goods.getItem(), c.goods.getCount()) : FolkTalk.article(c.goods.getItem().getName(c.goods).getString().toLowerCase(java.util.Locale.ROOT));
    }

    /** Into its hands: what a gift is worth to it, a third less than given by the player's own; no more than three a day count for much. */
    private static void handed(ServerLevel level, VillageFolkEntity g, Carried c, String who, long day, int worth) {
        Persona.Opinion op = g.persona().opinionOf(c.from, c.fromName);
        if (op.lastGiftDay != day) { op.lastGiftDay = day; op.giftsToday = 0; }
        int d = worth < 0 ? worth : op.giftsToday >= 3 ? 1 : Math.max(1, worth * 2 / 3);
        op.giftsToday++;
        String what = goods(c);
        ItemStack all = c.goods;
        c.goods = ItemStack.EMPTY;
        if (all.is(McAssistantMod.VILLAGE_COIN.get())) {                      // coins go into its purse
            int n = all.getCount();
            g.earn(n);
            CoinCensus.playerIn(g.ownerId(), n, c.from, PlayerFinance.Cat.GIFTS, "coins sent to " + g.displayNameCap());
        } else {
            if (worth >= 5) KeptGifts.received(g, all, who, day);
            if (worth >= 15 && all.get(net.minecraft.core.component.DataComponents.FOOD) == null) Homes.keepsake(all, g);
            ItemStack left = g.insertItem(all);
            if (!left.isEmpty()) g.spawnAtLocation(left);
        }
        g.persona().feelFor(c.from, c.fromName, d);
        if (worth > 0) g.persona().gotAGift(day, who);
        g.persona().remember(day, c.fromName + " sent me " + what, worth >= 12 ? 5 : 3);
        if (worth >= 5) level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, g.getX(), g.getY() + 2.1, g.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
        g.refreshMood();
    }

    /** Never handed over: back to the player it came from. */
    private static void giveBack(Player p, Carried c) {
        if (c.goods.isEmpty()) return;
        ItemStack s = c.goods;
        c.goods = ItemStack.EMPTY;
        Dealings.give(p, s);
    }

    /** Dead with somebody's present on it: it lies where it fell. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent e) {
        if (e.isCanceled() || !(e.getEntity() instanceof VillageFolkEntity f) || f.level().isClientSide) return;
        for (Carried c : f.persona().carrying) {
            if (c.goods.isEmpty()) continue;
            f.spawnAtLocation(c.goods);
            c.goods = ItemStack.EMPTY;
        }
    }

    // ------------------------------------------------------------------ for the tests

    public static int carryingForTests(VillageFolkEntity f) {
        int n = 0;
        for (Carried c : f.persona().carrying) if (!c.told) n++;
        return n;
    }

    /** Tests: it has looked long enough, and found nobody. */
    public static void giveUpForTests(VillageFolkEntity f) {
        for (Carried c : f.persona().carrying) {
            c.told = true;
            c.how = "I never did catch " + c.toName + ".";
        }
    }

    public static boolean holdForTests(ServerLevel level, VillageFolkEntity f) {
        return hold(level, f);
    }
}
