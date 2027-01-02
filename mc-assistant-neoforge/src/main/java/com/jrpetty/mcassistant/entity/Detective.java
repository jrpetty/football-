package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.DetectiveConfig;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.detective.Facts;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [detective] The detective game's books, kept with the world: every crime the folk commit of their own accord
 * (Misdeeds) with its truth, its clues and its case (Mystery); each player's standing with the game (false accusations
 * made, a badge at risk); and where the rest of the mod meets it.
 *
 * <p>The parts:
 * <ul>
 * <li><b>Misdeeds</b>: who turns to crime, what and why, the deed itself, and the evidence profile it leaves;</li>
 * <li><b>Breadcrumbs</b>: the clues laid in the world (prints, cloth, a note, blood, a lock, the weapon or the goods
 *     where the culprit hid them) and their collection as tagged evidence;</li>
 * <li><b>Panic</b>: the witnesses' reaction in the moment (a scream and a run, a shout, a parent's grab, the shopkeeper's
 *     "Thief!") and the shaken days after;</li>
 * <li><b>Questioning</b> and <b>Accusations</b>: the talk menu's light questions and the guilty's tells, the firm
 *     follow-up and the confession; the accusation and its price when it's wrong; the police search;</li>
 * <li><b>Casework</b>: the watch's own investigation of a case nobody is working, the scene (tape, markers, onlookers,
 *     the coroner), the arrest and the court;</li>
 * <li><b>CrimeBoard</b>: the board's pages, notes, bounties and followers, sent to the client's pinboard;</li>
 * <li><b>Bodies</b>: every death's body, and the API other systems call.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Detective extends com.jrpetty.mcassistant.SavedBook {

    private static final String ID = "mc_assistant_detective";
    /** Case numbers start here, clear of Crime's and Justice's. */
    static final int FIRST_ID = 700000;
    /** How long a closed case stays on the archive (days), and the most kept per town. */
    static final int KEEP_DAYS = 80, KEEP_MOST = 60;

    private final Map<Integer, Mystery> cases = new LinkedHashMap<>();
    private CompoundTag players = new CompoundTag();
    private int next = FIRST_ID;
    @Nullable private static Detective loose;

    public Detective() {}

    static Detective of() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            if (loose == null) loose = new Detective();
            return loose;
        }
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Detective::new, Detective::load, null), ID);
    }

    public static Detective load(CompoundTag tag, HolderLookup.Provider registries) {
        Detective d = new Detective();
        for (Tag x : tag.getList("cases", Tag.TAG_COMPOUND)) {
            try {
                Mystery m = Mystery.load((CompoundTag) x);
                d.cases.put(m.id, m);
            } catch (RuntimeException e) {
                com.mojang.logging.LogUtils.getLogger().warn("[MCA-DETECTIVE] a case could not be read", e);
            }
        }
        d.players = tag.getCompound("players");
        d.next = Math.max(FIRST_ID, tag.getInt("next"));
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag l = new ListTag();
        for (Mystery m : cases.values()) l.add(m.save());
        tag.put("cases", l);
        tag.put("players", players.copy());
        tag.putInt("next", next);
        return tag;
    }

    static void changed() {
        of().setDirty();
    }

    static int nextId() {
        Detective d = of();
        d.next++;
        d.setDirty();
        return d.next;
    }

    static void add(Mystery m) {
        Detective d = of();
        d.cases.put(m.id, m);
        d.setDirty();
    }

    @Nullable
    public static Mystery get(int id) {
        return of().cases.get(id);
    }

    /** A town's cases, the latest first. */
    public static List<Mystery> cases(UUID village) {
        List<Mystery> out = new ArrayList<>();
        for (Mystery m : of().cases.values()) if (m.village.equals(village)) out.add(m);
        out.sort((a, b) -> Integer.compare(b.id, a.id));
        return out;
    }

    /** A town's current cases (open to before the court), the latest first. */
    public static List<Mystery> current(UUID village) {
        List<Mystery> out = new ArrayList<>();
        for (Mystery m : cases(village)) if (m.status.current()) out.add(m);
        return out;
    }

    public static List<Mystery> all() {
        return new ArrayList<>(of().cases.values());
    }

    /** [crimefix] A town's detective cases reported, done on this day or since (the crime stats count them beside the petty book's). */
    public static List<Mystery> reportedSince(UUID village, long sinceDay) {
        List<Mystery> out = new ArrayList<>();
        for (Mystery m : cases(village)) if (m.reported && m.time / 24000L >= sinceDay) out.add(m);
        return out;
    }

    /** A player's standing with the game: false accusations, apologies owed, the case it is working. */
    static CompoundTag player(UUID id) {
        Detective d = of();
        String k = id.toString();
        if (!d.players.contains(k)) d.players.put(k, new CompoundTag());
        return d.players.getCompound(k);
    }

    // ------------------------------------------------------------------ notes, and the followers told

    /** A note on the case by a person (its face and name go with it), or by the watch's book (author null). */
    static Mystery.Note note(Mystery m, @Nullable Entity author, String text, boolean auto) {
        long now = now();
        Mystery.Note n;
        if (author instanceof VillageFolkEntity f) {
            n = new Mystery.Note(f.getUUID(), f.displayNameCap(), false, f.clientLook(), f.clientMarks(), text, now, auto);
        } else if (author instanceof Player p) {
            n = new Mystery.Note(p.getUUID(), p.getName().getString(), true, 0L, 0, text, now, auto);
        } else {
            n = new Mystery.Note(null, "The watch's book", false, 0L, 0, text, now, true);
        }
        m.notes.add(n);
        while (m.notes.size() > 80) m.notes.remove(0);
        if (author instanceof Player p && m.investigatorPlayer && p.getUUID().equals(m.investigator)) Casework.touch(m);   // [crimefix] its player at work
        changed();
        tell(m, (author == null ? "" : n.name + ": ") + text, author instanceof Player p ? p.getUUID() : null);
        CrimeBoard.refresh(m.village);
        return n;
    }

    /**
     * Followers of the case who are online hear of an update (all but the one who made it). [crimefix] Not every note as
     * it is written: a follower hears at most once a minute, the first at once and the rest as a digest (the latest, and
     * how many more are on the board).
     */
    static void tell(Mystery m, String what, @Nullable UUID not) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long game = server.overworld().getGameTime();
        for (UUID u : m.followers) {
            if (u.equals(not)) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p == null) continue;
            Digest d = DIGESTS.computeIfAbsent(u, k -> new Digest());
            d.add(m, what);
            if (d.last < 0 || game < d.last || game - d.last >= DIGEST_GAP) d.send(p, game);
        }
    }

    /** [crimefix] A follower's updates waiting to be told: by case, the latest line and how many came in. */
    static final class Digest {
        long last = -1;
        final Map<Integer, String[]> latest = new LinkedHashMap<>();
        final Map<Integer, Integer> count = new LinkedHashMap<>();

        void add(Mystery m, String what) {
            latest.put(m.id, new String[]{ m.title(), what });
            count.merge(m.id, 1, Integer::sum);
        }

        void send(ServerPlayer p, long game) {
            last = game;
            if (latest.isEmpty()) return;
            if (latest.size() == 1) {
                Map.Entry<Integer, String[]> e = latest.entrySet().iterator().next();
                int more = count.getOrDefault(e.getKey(), 1) - 1;
                p.sendSystemMessage(Component.literal("[Case " + e.getKey() + ": " + e.getValue()[0] + "] ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(e.getValue()[1] + (more > 0 ? " (and " + more + (more == 1 ? " more note" : " more notes") + " on the board)" : ""))
                        .withStyle(ChatFormatting.GRAY)));
            } else {
                List<String> titles = new ArrayList<>();
                int n = 0;
                for (Map.Entry<Integer, String[]> e : latest.entrySet()) { titles.add(e.getValue()[0]); n += count.getOrDefault(e.getKey(), 1); }
                p.sendSystemMessage(Component.literal("[Crime board] ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(n + " updates on " + latest.size() + " cases: " + String.join("; ", titles) + ".").withStyle(ChatFormatting.GRAY)));
            }
            latest.clear();
            count.clear();
        }
    }

    static final Map<UUID, Digest> DIGESTS = new java.util.concurrent.ConcurrentHashMap<>();
    static final long DIGEST_GAP = 1200;

    /** The digests due, sent (from the round). */
    static void digests(MinecraftServer server) {
        long game = server.overworld().getGameTime();
        for (Map.Entry<UUID, Digest> e : DIGESTS.entrySet()) {
            Digest d = e.getValue();
            if (d.latest.isEmpty()) continue;
            if (d.last >= 0 && game >= d.last && game - d.last < DIGEST_GAP) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) { DIGESTS.remove(e.getKey()); continue; }
            d.send(p, game);
        }
    }

    // ------------------------------------------------------------------ [crimefix] word and coins kept for a player till it is online

    /** A word for a player: told now if it is online, else when it next logs in. */
    static void mail(UUID who, String text) {
        CompoundTag pl = player(who);
        ListTag l = pl.getList("mail", Tag.TAG_STRING);
        l.add(net.minecraft.nbt.StringTag.valueOf(text));
        while (l.size() > 12) l.remove(0);
        pl.put("mail", l);
        changed();
        deliverIfOnline(who);
    }

    /** Coins owed a player (a bounty earned, a bounty paid back): handed over now if it is online, else when it next logs in. */
    static void owe(UUID who, int coins, String text) {
        if (coins <= 0) return;
        CompoundTag pl = player(who);
        pl.putInt("owed", pl.getInt("owed") + coins);
        ListTag l = pl.getList("mail", Tag.TAG_STRING);
        l.add(net.minecraft.nbt.StringTag.valueOf(text));
        while (l.size() > 12) l.remove(0);
        pl.put("mail", l);
        changed();
        deliverIfOnline(who);
    }

    /** [suspects] A thing held as evidence, back to a player: now if it is online, else when it next logs in. */
    static void returnItem(UUID who, net.minecraft.world.item.ItemStack s, String text) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        CompoundTag pl = player(who);
        ListTag l = pl.getList("returns", Tag.TAG_COMPOUND);
        if (server != null) l.add(s.save(server.registryAccess()));
        pl.put("returns", l);
        ListTag mail = pl.getList("mail", Tag.TAG_STRING);
        mail.add(net.minecraft.nbt.StringTag.valueOf(text));
        pl.put("mail", mail);
        changed();
        deliverIfOnline(who);
    }

    private static void deliverIfOnline(UUID who) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerPlayer p = server == null ? null : server.getPlayerList().getPlayer(who);
        if (p != null) deliver(p);
    }

    /** What is kept for this player, given it. */
    static void deliver(ServerPlayer p) {
        CompoundTag pl = player(p.getUUID());
        int owed = pl.getInt("owed");
        if (owed > 0) {
            CrimeBoard.giveCoins(p, owed);
            pl.remove("owed");
        }
        // [suspects] Things the watch held as evidence, handed back.
        ListTag back = pl.getList("returns", Tag.TAG_COMPOUND);
        for (int i = 0; i < back.size(); i++) {
            net.minecraft.world.item.ItemStack s = net.minecraft.world.item.ItemStack.parseOptional(p.registryAccess(), back.getCompound(i));
            if (!s.isEmpty() && !p.getInventory().add(s)) p.drop(s, false);
        }
        if (!back.isEmpty()) { pl.remove("returns"); changed(); }
        ListTag l = pl.getList("mail", Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) p.sendSystemMessage(Component.literal(l.getString(i)).withStyle(ChatFormatting.GOLD));
        pl.remove("mail");
        if (owed > 0 || !l.isEmpty()) changed();
    }

    @SubscribeEvent
    public static void onLogin(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) com.jrpetty.mcassistant.Guard.run("the detective's post", () -> deliver(p));
    }

    static long now() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? 0L : server.overworld().getDayTime();
    }

    /** "Day 12, late evening". */
    static String when(long t) {
        long day = t / 24000L, h = Math.floorMod(t, 24000L);
        String part = h < 1000 ? "dawn" : h < 5000 ? "morning" : h < 7000 ? "midday" : h < 11000 ? "afternoon" : h < 13000 ? "evening"
            : h < 18000 ? "night" : h < 22000 ? "small hours" : "before dawn";
        return "Day " + day + ", " + part;
    }

    // ------------------------------------------------------------------ the folk as they are

    /** A grown folk as it is now (the culprit at the deed; each suspect at the hour). */
    static Facts factsOf(VillageFolkEntity f, boolean accounted, String carrying) {
        if (!Looks.known(f.clientLook())) {                                 // a newcomer whose face isn't out yet: settled now
            if (!f.individual().genes.rolled) Looks.founder(f.individual().genes, f.getUUID(), null);
            Individual.refreshLook(f);
        }
        long look = f.clientLook();
        boolean known = Looks.known(look);
        Looks.Genes g = f.individual().genes;
        boolean male = known ? Looks.male(look) : g.male;
        float h = known ? Looks.heightOfStep(Looks.heightStepOf(look)) : 1.0F;
        int height = h < 0.935F ? 0 : h < 0.975F ? 1 : h < 1.02F ? 2 : h < 1.05F ? 3 : 4;
        int b = known ? Looks.build(look) : 1;
        int build = b == 0 ? 0 : b == 2 ? 2 : 1;
        int tone = known ? Math.min(9, Looks.tone(look)) : -1;
        int hair = !known ? -1 : Looks.grey(look) >= 4 ? 10 : Math.min(9, Looks.hair(look));
        int facial = known ? Math.min(6, Looks.facial(look)) : 0;
        AssistantEntity.StationTask t = f.stationTask();
        String trade = t == null || t == AssistantEntity.StationTask.NONE ? "" : t.name();
        String outfit = t == null ? "plain clothes" : Mischief.outfit(t);
        int colour = f.style().rolled() ? f.style().main() : -1;
        boolean limp = f.getHealth() < f.getMaxHealth() * 0.7F;
        net.minecraft.core.BlockPos home = f.getHome();
        return new Facts(f.getUUID(), f.displayNameCap(), male, f.ageYears(), height, build, tone, hair, facial, trade, outfit, colour, false,
            carrying, limp, Facts.bootOf(male, height, build), home == null ? 0 : home.getX(), home == null ? 0 : home.getZ(), home != null,
            accounted, look, f.clientMarks());
    }

    static CompoundTag saveFacts(Facts f) {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", f.id());
        t.putString("name", f.name());
        t.putBoolean("male", f.male());
        t.putInt("age", f.age());
        t.putByte("h", (byte) f.height());
        t.putByte("b", (byte) f.build());
        t.putByte("tone", (byte) f.tone());
        t.putByte("hair", (byte) f.hair());
        t.putByte("fac", (byte) f.facial());
        t.putString("trade", f.trade());
        t.putString("outfit", f.outfit());
        t.putByte("col", (byte) f.colour());
        t.putBoolean("hood", f.hooded());
        t.putString("carry", f.carrying());
        t.putBoolean("limp", f.limp());
        t.putByte("boot", (byte) f.boot());
        t.putInt("hx", f.homeX());
        t.putInt("hz", f.homeZ());
        t.putBoolean("home", f.hasHome());
        t.putBoolean("acc", f.accounted());
        t.putLong("look", f.look());
        t.putInt("marks", f.marks());
        if (f.player()) t.putBoolean("pl", true);                          // [suspects]
        return t;
    }

    static Facts loadFacts(CompoundTag t) {
        return new Facts(t.getUUID("id"), t.getString("name"), t.getBoolean("male"), t.getInt("age"), t.getByte("h"), t.getByte("b"),
            t.getByte("tone"), t.getByte("hair"), t.getByte("fac"), t.getString("trade"), t.getString("outfit"), t.getByte("col"),
            t.getBoolean("hood"), t.getString("carry"), t.getBoolean("limp"), t.getByte("boot"), t.getInt("hx"), t.getInt("hz"),
            t.getBoolean("home"), t.getBoolean("acc"), t.getLong("look"), t.getInt("marks"), t.getBoolean("pl"));
    }

    // ------------------------------------------------------------------ the folk's part

    /**
     * From the folk's tick (VillageFolkEntity.aiStep): a folk in a panic or shaken, about a crime of its own or hurrying
     * home after it, on an errand for a case (a clue, the tape, a body), or giving itself away. True while one of them has
     * it; its own day waits.
     */
    public static boolean hold(VillageFolkEntity f, ServerLevel level) {
        if (f.isShowcase() || f.ownerId() == null || !f.isAlive()) return false;
        String doing = Panic.hold(f, level);
        if (doing == null) doing = Misdeeds.hold(f, level);
        if (doing == null) doing = PlayerSuspects.hold(f, level);          // [suspects] a guard sent to a player
        if (doing == null) doing = Casework.hold(f, level);
        if (doing == null) doing = Questioning.hold(f, level);
        if (doing == null) return false;
        f.hobbyNow = doing;
        f.lastLeisureTick = f.tickCount;
        return true;
    }

    /** The talk screen's flags (FolkTalk.contextFlags). */
    public static String contextFlags(VillageFolkEntity f, ServerPlayer p) {
        return Questioning.contextFlags(f, p);
    }

    /** The talk menu's Case phrases (FolkTalk.answer). Null for anything else. */
    @Nullable
    public static String heard(VillageFolkEntity f, ServerPlayer p, String text) {
        String said = Questioning.heard(f, p, text);
        if (said != null) {                                                  // [crimefix] a question is work on the player's own case
            Mystery m = Questioning.caseFor(f, p);
            if (m != null && m.investigatorPlayer && p.getUUID().equals(m.investigator)) Casework.touch(m);
        }
        return said;
    }

    /** The crier's lines (Crime.crierLines). */
    public static List<String> crierLines(UUID village, long day) {
        return Casework.crier(village, day);
    }

    /** A line for Your life in town: what the watch is working. */
    public static String lifeLine(UUID village) {
        int open = 0;
        for (Mystery m : current(village)) if (m.reported) open++;
        return open == 0 ? "Nothing open. A quiet town, for now." : open + (open == 1 ? " open case" : " open cases") + " on the crime board";
    }

    /** The town's books' Cases page (Crime.report): the detective cases as case files, the latest first. */
    public static List<CompoundTag> casebook(UUID village) {
        List<CompoundTag> out = new ArrayList<>();
        for (Mystery m : cases(village)) {
            if (!m.reported) continue;
            CompoundTag t = new CompoundTag();
            t.putInt("id", m.id);
            t.putString("title", m.title());
            t.putLong("day", m.time / 24000L);
            t.putString("hour", when(m.time));
            t.putString("stage", switch (m.status) {
                case OPEN -> "QUESTIONING";
                case SUSPECT -> "ACCUSED";
                case ARREST, COURT -> "TRIAL";
                case SOLVED -> "CONVICTED";
                case COLD -> "UNSOLVED";
            });
            t.putString("status", m.status.words.toLowerCase(java.util.Locale.ROOT) + " (" + m.strength().toLowerCase(java.util.Locale.ROOT) + ")");
            t.putString("what", Casework.cap(m.what()));
            t.putString("victim", m.victimName);
            t.putString("investigator", m.investigatorName);
            t.putString("accused", m.accusedName);
            t.putString("verdict", m.verdict);
            t.putString("sentence", "");
            ListTag clues = new ListTag();
            for (Mystery.Clue c : m.clues) if (c.found) clues.add(net.minecraft.nbt.StringTag.valueOf(c.text));
            t.put("clues", clues);
            t.put("witnesses", new ListTag());
            t.put("suspects", new ListTag());
            ListTag notes = new ListTag();
            for (Mystery.Note n : m.notes) notes.add(net.minecraft.nbt.StringTag.valueOf(when(n.time) + ": " + n.name + ": " + n.text));
            t.put("notes", notes);
            out.add(t);
        }
        return out;
    }

    /** From PlayerLaw's badge arrest: {caseId, why} if this folk stands accused on a detective case, else null. */
    @Nullable
    public static Object[] badgeCharge(ServerLevel level, ServerPlayer p, VillageFolkEntity f) {
        return Accusations.badgeCharge(level, p, f);
    }

    /** The player's pages this game adds (PlayerLife). */
    public static void pages(Map<String, PlayerLife.Page> pages) {
        pages.put("crimes", new CrimeBoard.LifeCrimes());
        pages.put("accuse", new Accusations.Page());
        pages.put("body", new Bodies.Page());
        PlayerSuspects.pages(pages);                                        // [suspects] a player suspect, its alibi, a search
    }

    // ------------------------------------------------------------------ the operators' stage

    /**
     * Operators only, for the camera (never a player's way in): {@code /village crime mystery <kind> [now] [profile] [seed]}.
     * The least honest grown folk near the operator plans the crime and goes to do it (or, with "now", does it at once
     * on the folk nearest the operator, and to the chest, barrel, window, lamp or fence nearest the operator), on a
     * fitting victim; the evidence profile may be named (single, medium, obvious, subtle) and the planner's luck fixed by
     * a seed, for the same scene take after take. {@code /village crime mystery clear} closes the scenes near the operator
     * and puts everything back.
     */
    public static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> stageCommand() {
        com.mojang.brigadier.suggestion.SuggestionProvider<net.minecraft.commands.CommandSourceStack> kinds = (ctx, b) -> {
            for (Mystery.Kind k : Mystery.Kind.values()) b.suggest(k.name().toLowerCase(java.util.Locale.ROOT));
            return b.buildFuture();
        };
        var kind = net.minecraft.commands.Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word()).suggests(kinds)
            .executes(ctx -> stage(ctx, false, "", null))
            .then(net.minecraft.commands.Commands.literal("now").executes(ctx -> stage(ctx, true, "", null))
                .then(net.minecraft.commands.Commands.argument("profile", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(ctx -> stage(ctx, true, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "profile"), null))
                    // [crimescene] the evidence planner's luck fixed, for the same scene take after take
                    .then(net.minecraft.commands.Commands.argument("seed", com.mojang.brigadier.arguments.LongArgumentType.longArg())
                        .executes(ctx -> stage(ctx, true, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "profile"),
                            com.mojang.brigadier.arguments.LongArgumentType.getLong(ctx, "seed"))))));
        var who = net.minecraft.commands.arguments.EntityArgument.player();
        return net.minecraft.commands.Commands.literal("mystery").requires(src -> src.hasPermission(2))
            // a player sworn in as a special constable of the nearest town, badge and all (for the camera)
            .then(net.minecraft.commands.Commands.literal("swear").then(net.minecraft.commands.Commands.argument("player", who).executes(ctx -> {
                ServerPlayer p = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                Villages.Village v = Villages.nearest(p.level(), p.blockPosition(), 160);
                if (v == null) { ctx.getSource().sendFailure(Component.literal("No town near " + p.getName().getString())); return 0; }
                PlayerLaw.constable(v.id(), p.getUUID()).putLong("sworn", Math.max(1, p.level().getDayTime() / 24000L));
                Police.changed();
                net.minecraft.world.item.ItemStack badge = badgeForTests(v.id(), p.getName().getString());
                if (!p.getInventory().add(badge)) p.drop(badge, false);
                ctx.getSource().sendSuccess(() -> Component.literal("DETECTIVE " + p.getName().getString() + " sworn to " + Villages.name(v.id())), false);
                return 1;
            })))
            // the crime board opened for a player, at its first case
            .then(net.minecraft.commands.Commands.literal("board").then(net.minecraft.commands.Commands.argument("player", who).executes(ctx -> {
                ServerPlayer p = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                CrimeBoard.open(p, p.blockPosition(), -1);
                return 1;
            })))
            // [crimescene] the scenes within 48 blocks closed and cleaned up at once, everything put back (for another take)
            .then(net.minecraft.commands.Commands.literal("clear").executes(ctx -> {
                ServerLevel level = ctx.getSource().getLevel();
                net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(ctx.getSource().getPosition());
                int n = 0;
                for (Mystery m : all()) {
                    if (m.where.distSqr(at) > 48 * 48 || m.was.isEmpty() && m.tape.isEmpty() && m.traces.isEmpty()) continue;
                    Villages.Village v = Villages.get(m.village);
                    if (v != null && !v.dim().equals(level.dimension())) continue;
                    if (m.status.current()) {
                        m.status = Mystery.Status.COLD;
                        m.closedAt = level.getDayTime();
                        note(m, null, "Closed for the camera.", true);
                        CrimeBoard.settle(level, m);                         // [crimefix] its bounty back to its posters
                    }
                    Casework.clean(level, m);
                    BodyEntity b = Casework.body(level, m);
                    if (b != null) Bodies.bury(b, "taken away");
                    n++;
                }
                int done = n;
                ctx.getSource().sendSuccess(() -> Component.literal("DETECTIVE " + done + (done == 1 ? " scene" : " scenes") + " cleared."), false);
                return done;
            }))
            // [suspects] a crime done "by" the player nearest the operator (not the operator, if anybody else is about), unseen
            .then(net.minecraft.commands.Commands.literal("by").then(net.minecraft.commands.Commands.argument("kind",
                com.mojang.brigadier.arguments.StringArgumentType.word()).suggests(kinds).executes(Detective::stageByPlayer)))
            .then(kind);
    }

    /**
     * [suspects] Operators only, for the camera: {@code /village crime mystery by <murder|assault|burglary|shoplifting|vandalism>}.
     * The player nearest the operator (another than the operator, if there is one) does it, for real, as if nobody saw:
     * the nearest folk killed or struck, the nearest chest's dearest thing taken, the nearest window or lamp broken.
     */
    private static int stageByPlayer(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx) {
        var src = ctx.getSource();
        ServerLevel level = src.getLevel();
        net.minecraft.world.phys.Vec3 here = src.getPosition();
        Mystery.Kind kind;
        try { kind = Mystery.Kind.valueOf(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "kind").toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException e) { src.sendFailure(Component.literal("No such crime.")); return 0; }
        ServerPlayer self = src.getPlayer(), p = null;
        for (ServerPlayer o : level.players()) {
            if (o == self || o.isSpectator()) continue;
            if (p == null || o.distanceToSqr(here) < p.distanceToSqr(here)) p = o;
        }
        if (p == null) p = self;
        if (p == null) { src.sendFailure(Component.literal("No player to do it.")); return 0; }
        Villages.Village v = Villages.nearest(level, p.blockPosition(), 128);
        if (v == null) { src.sendFailure(Component.literal("No town near " + p.getName().getString() + ".")); return 0; }
        String said = PlayerCases.stage(level, v, p, kind);
        src.sendSuccess(() -> Component.literal(said), false);
        return 1;
    }

    private static int stage(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx, boolean now, String profile,
                             @Nullable Long seed) {
        var src = ctx.getSource();
        ServerLevel level = src.getLevel();
        net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(src.getPosition());
        Villages.Village v = Villages.nearest(level, at, 128);
        Mystery.Kind kind;
        try { kind = Mystery.Kind.valueOf(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "kind").toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException e) { src.sendFailure(Component.literal("No such crime.")); return 0; }
        if (v == null) { src.sendFailure(Component.literal("No town near here.")); return 0; }
        VillageFolkEntity culprit = null, victim = null;
        long day = level.getDayTime() / 24000L;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || f.distanceToSqr(src.getPosition()) > 64 * 64 || !Mischief.eligible(f, day)) continue;
            if (culprit == null || Mischief.honesty(f) < Mischief.honesty(culprit)) culprit = f;
        }
        if (culprit == null) { src.sendFailure(Component.literal("Nobody near enough could be tempted.")); return 0; }
        // [crimescene] With "now", for the camera: the victim is whoever stands nearest the operator, and the thing broken
        // into or smashed is the one nearest the operator, so the scene is where the camera is.
        net.minecraft.world.phys.Vec3 here = now ? src.getPosition() : culprit.position();
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || f == culprit || f.isBaby() || !f.isAlive()) continue;
            if (victim == null || f.distanceToSqr(here) < victim.distanceToSqr(here)) victim = f;
        }
        net.minecraft.core.BlockPos target = null;
        if (now && (kind == Mystery.Kind.BURGLARY || kind == Mystery.Kind.SHOPLIFTING || kind == Mystery.Kind.VANDALISM)) {
            double bd = Double.MAX_VALUE;
            for (net.minecraft.core.BlockPos q : net.minecraft.core.BlockPos.betweenClosed(at.offset(-6, -3, -6), at.offset(6, 4, 6))) {
                boolean fits = kind == Mystery.Kind.VANDALISM ? Mischief.breakable(level.getBlockState(q))
                    : level.getBlockEntity(q) instanceof net.minecraft.world.Container && !(level.getBlockEntity(q) instanceof net.minecraft.world.level.block.entity.HopperBlockEntity);
                if (!fits) continue;
                double d = q.distSqr(at);
                if (d < bd) { bd = d; target = q.immutable(); }
            }
        }
        if (!profile.isEmpty()) {
            try { Breadcrumbs.PROFILE_FOR_TESTS = com.jrpetty.mcassistant.detective.EvidencePlan.Profile.valueOf(profile.toUpperCase(java.util.Locale.ROOT)); }
            catch (IllegalArgumentException ignored) { }
        }
        String said;
        if (seed != null) Breadcrumbs.SEED_FOR_TESTS = seed;
        try {
            if (now) {
                Mystery m = Misdeeds.commitNow(level, culprit, kind, kind == Mystery.Kind.SHOPLIFTING || kind == Mystery.Kind.VANDALISM ? null : victim, target);
                said = m == null ? "It couldn't be done here." : "DETECTIVE case " + m.id + ": " + m.title() + " (" + m.profile + ", " + m.clues.size()
                    + " clues) by " + m.culpritName() + " at " + m.where.toShortString() + ".";
            } else {
                boolean ok = Misdeeds.plan(level, v, culprit, kind, kind == Mystery.Kind.SHOPLIFTING || kind == Mystery.Kind.VANDALISM ? null : victim, true);
                said = ok ? "DETECTIVE " + culprit.displayNameCap() + " means to do " + kind.word + ", and is on the way." : "Nothing of that kind to be had here.";
            }
        } finally {
            if (now) Breadcrumbs.PROFILE_FOR_TESTS = null;
            Breadcrumbs.SEED_FOR_TESTS = null;
        }
        src.sendSuccess(() -> Component.literal(said), false);
        return 1;
    }

    // ------------------------------------------------------------------ the round

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        int tick = server.getTickCount();
        if (tick % 20 != 7) return;
        ServerLevel level = server.overworld();
        com.jrpetty.mcassistant.Guard.run("the detective's round", () -> {
            // [crimescene] every world a town stands in (a Nether town's crimes are worked in the Nether)
            for (ServerLevel l : server.getAllLevels()) {
                if (l != level && Villages.every().stream().noneMatch(v -> v.dim().equals(l.dimension()))) continue;
                if (DetectiveConfig.enabled()) Misdeeds.round(l);
                Casework.round(l);
                PlayerSuspects.round(l);                                    // [suspects] questions left unanswered
            }
            prune(level);
            digests(server);                                                // [crimefix] the followers' digests due
            CrimeBoard.flush(server);                                       // [crimefix] the boards open, sent fresh once a second at most
        });
    }

    /** [crimefix] The game time closed cases were last pruned (the round is every 20 ticks; a minute between prunings). */
    static long lastPrune = Long.MIN_VALUE;

    /** Closed cases past keeping: the archive keeps the last {@link #KEEP_MOST} a town, none older than {@link #KEEP_DAYS} days. */
    static void prune(ServerLevel level) {
        long game = level.getGameTime();
        if (lastPrune != Long.MIN_VALUE && game >= lastPrune && game - lastPrune < 1200) return;
        lastPrune = game;
        long day = level.getDayTime() / 24000L;
        Detective d = of();
        Map<UUID, Integer> kept = new java.util.HashMap<>();
        List<Mystery> sorted = new ArrayList<>(d.cases.values());
        sorted.sort((a, b) -> Integer.compare(b.id, a.id));
        for (Mystery m : sorted) {
            if (m.status.current() || m.cleanAt > 0) continue;              // [crimefix] never one whose scene is still to be cleaned up
            int n = kept.merge(m.village, 1, Integer::sum);
            if (n > KEEP_MOST || m.closedAt > 0 && day - m.closedAt / 24000L > KEEP_DAYS) {
                d.cases.remove(m.id);
                d.setDirty();
            }
        }
    }

    /** Forget only what lives in memory (between tests, and as a world opens). The books stay with the world. */
    public static void resetForTests() {
        Misdeeds.resetForTests();
        Panic.resetForTests();
        Casework.resetForTests();
        Questioning.resetForTests();
        CrimeBoard.resetForTests();
        DetectiveConfig.resetForTests();
        Breadcrumbs.PROFILE_FOR_TESTS = null;
        Breadcrumbs.SEED_FOR_TESTS = null;
        Breadcrumbs.ONLY_FOR_TESTS = null;
        Accusations.SEARCHES.clear();
        DIGESTS.clear();
        Casework.PINGED.clear();
        PlayerSuspects.resetForTests();
        lastPrune = Long.MIN_VALUE;
    }

    // ------------------------------------------------------------------ for the tests

    /** The other features' game tests: no folk turns to crime of its own accord under them. */
    public static void standDownForTests(boolean down) { Misdeeds.stoodDown = down; }

    public static Mystery commitForTests(ServerLevel level, VillageFolkEntity f, Mystery.Kind kind, @Nullable VillageFolkEntity victim,
                                         @Nullable net.minecraft.core.BlockPos target) {
        return Misdeeds.commitNow(level, f, kind, victim, target);
    }

    public static boolean planForTests(ServerLevel level, VillageFolkEntity f, Mystery.Kind kind, @Nullable VillageFolkEntity victim) {
        Villages.Village v = f.ownerId() == null ? null : Villages.get(f.ownerId());
        return v != null && Misdeeds.plan(level, v, f, kind, victim, true);
    }

    public static void profileForTests(@Nullable com.jrpetty.mcassistant.detective.EvidencePlan.Profile p) {
        Breadcrumbs.profileForTests(p);
        Breadcrumbs.LOG_FOR_TESTS = p != null;
    }

    public static void hurryForTests(boolean on) { Casework.hurry = on; }

    /** Only these kinds of clue may be laid (null: any). */
    public static void onlyCluesForTests(@Nullable java.util.Set<String> kinds) { Breadcrumbs.ONLY_FOR_TESTS = kinds; }

    public static java.util.Map<UUID, UUID> alibisForTests(Mystery m) { return java.util.Map.copyOf(m.alibis); }

    public static void hangBoardForTests(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        if (v != null) Casework.hangBoard(level, v);
    }

    /** The evidence planner's luck, fixed (null: the level's own). */
    public static void seedForTests(@Nullable Long seed) { Breadcrumbs.SEED_FOR_TESTS = seed; }

    public static void roundForTests(ServerLevel level) { Casework.round(level); }

    public static void reportForTests(ServerLevel level, Mystery m) {
        Villages.Village v = Villages.get(m.village);
        if (v != null) Casework.report(level, v, m, "a test");
    }

    public static void homeForTests(ServerLevel level, VillageFolkEntity f) {
        Misdeeds.Flight fl = Misdeeds.FLEEING.get(f.getUUID());
        if (fl != null) Misdeeds.home(level, f, fl);
    }

    @Nullable
    public static String askForTests(VillageFolkEntity f, ServerPlayer p, String text) { return Questioning.heard(f, p, text); }

    public static String accuseForTests(ServerLevel level, VillageFolkEntity f, ServerPlayer p, Mystery m) { return Accusations.accuse(level, f, p, m); }

    public static void findForTests(ServerLevel level, Mystery m, Mystery.Clue c, @Nullable Entity by) { Breadcrumbs.found(level, m, c, by); }

    public static String panicForTests(VillageFolkEntity f) {
        Panic.State s = Panic.STATES.get(f.getUUID());
        return s == null ? "" : s.mode.name();
    }

    public static boolean searchingForTests(UUID player) { return Accusations.searchingForTests(player); }

    public static String searchForTests(VillageFolkEntity f, ServerPlayer p) { return Accusations.search(f, p); }

    public static int caseOfForTests(net.minecraft.world.item.ItemStack s) { return Misdeeds.caseOf(s); }

    public static boolean policeForTests(UUID village, ServerPlayer p) { return Accusations.police(village, p); }

    public static List<Mystery> casesForTests(UUID village) { return cases(village); }

    public static Mystery caseForTests(int id) { return get(id); }

    public static Facts factsForTests(VillageFolkEntity f) { return factsOf(f, false, ""); }

    public static void noteForTests(Mystery m, @Nullable Entity author, String text) { note(m, author, text, author == null); }

    public static void noteForTests(Mystery m, @Nullable Entity author, String text, boolean auto) { note(m, author, text, auto); }

    /** A Constable's Badge sworn to a town, as the watch hands them out. */
    public static net.minecraft.world.item.ItemStack badgeForTests(UUID village, String holder) {
        net.minecraft.world.item.ItemStack b = new net.minecraft.world.item.ItemStack(com.jrpetty.mcassistant.item.PoliceItems.CONSTABLE_BADGE.get());
        PlayerLaw.bind(b, village, holder);
        return b;
    }

    public static void markForTests(net.minecraft.world.item.ItemStack s, int caseId) { Misdeeds.mark(s, caseId, ""); }

    /** A search run to its end at once (the player's ticks drive it in a game). */
    public static void searchAllForTests(ServerPlayer p) {
        for (int i = 0; i < 2000 && Accusations.SEARCHES.containsKey(p.getUUID()); i++) {
            Accusations.Search s = Accusations.SEARCHES.get(p.getUUID());
            Accusations.step(p, s);
        }
    }

    public static CompoundTag playerForTests(UUID id) { return player(id); }

    // ------------------------------------------------------------------ [crimescene] for the tests

    /** The scene taped now (the watch's cordon), as the round would. */
    public static void tapeForTests(ServerLevel level, Mystery m) { Casework.tape(level, m); }

    /** The case closed (cold) and its scene cleaned up at once. */
    public static void closeAndCleanForTests(ServerLevel level, Mystery m) {
        if (m.status.current()) { m.status = Mystery.Status.COLD; m.closedAt = level.getDayTime(); }
        Casework.clean(level, m);
    }

    /** One look at the living scene (the lid, the trampling, the weather), as the round does. */
    public static void sceneTickForTests(ServerLevel level, Mystery m) { Scene.tick(level, m); }

    /** The rain, or the days, on the scene now. */
    public static void weatherForTests(ServerLevel level, Mystery m) { m.weathered = false; Scene.weather(level, m, "rain"); }

    /** The case written out and read back, as a save and a restart do; the books keep the one read back. */
    public static Mystery reloadForTests(Mystery m) {
        Mystery back = Mystery.load(m.save());
        Detective d = of();
        d.cases.put(back.id, back);
        d.setDirty();
        return back;
    }

    /** Is this trace one that is always left (the last of its trail)? */
    public static boolean keptForTests(Mystery m, net.minecraft.core.BlockPos p) { return Scene.kept(m, p); }

    /** The alibi an innocent would give: whom it names (or null, alone). */
    @Nullable
    public static UUID friendForTests(VillageFolkEntity f, Mystery m) { return Questioning.friendOf(f, m, true); }

    /** What a clue suggests, in words. */
    public static String suggestsForTests(Mystery.Clue c) { return Breadcrumbs.suggests(c); }

    // ------------------------------------------------------------------ [crimefix] for the tests

    /** The watch's questioning, once, as its round does when every clue is found (the guilty slips, an innocent's alibi holds). */
    public static void questionForTests(ServerLevel level, Mystery m) { Casework.question(level, m, null, level.getGameTime()); }

    /** Would the court convict the one named on what the case has now? */
    public static boolean convictsForTests(Mystery m) { return Casework.convicts(m); }

    /** The court sits on the case now (as if presented). */
    public static void courtForTests(ServerLevel level, Mystery m) {
        Villages.Village v = Villages.get(m.village);
        if (v != null) Casework.court(level, v, m, true);
    }

    /** The case named and arrested as the round would (the watch's or a player's naming): status ARREST. */
    public static void arrestForTests(ServerLevel level, Mystery m, UUID who, String name) {
        Casework.name(level, m, who, name, null);
        Casework.arrested(level, m, null);
    }

    /** The prune now (the round's own runs at most once a minute of game time, and has just run). */
    public static void pruneForTests(ServerLevel level) {
        lastPrune = Long.MIN_VALUE;
        prune(level);
    }

    /** Closed cases put straight on a town's archive, closed this many days ago (to test the archive's bounds). */
    public static void archiveForTests(UUID village, int n, long closedDay) {
        for (int i = 0; i < n; i++) {
            Mystery m = new Mystery(nextId(), village, Mystery.Kind.PICKPOCKET, closedDay * 24000L, net.minecraft.core.BlockPos.ZERO, "the test",
                null, "nobody");
            m.status = Mystery.Status.SOLVED;
            m.reported = true;
            m.closedAt = closedDay * 24000L + 100;
            add(m);
        }
    }

    /** The coins and words kept for a player till it is next online. */
    public static int owedForTests(UUID player) { return player(player).getInt("owed"); }

    public static int mailForTests(UUID player) { return player(player).getList("mail", Tag.TAG_STRING).size(); }

    /** The updates waiting in a follower's digest. */
    public static int digestForTests(UUID player) {
        Digest d = DIGESTS.get(player);
        int n = 0;
        if (d != null) for (int c : d.count.values()) n += c;
        return n;
    }

    /** A player investigator's last work set back this far (in game time and day time), to test the hand-back. */
    public static void idleForTests(Mystery m, long ticks) {
        if (m.activeGame == Long.MIN_VALUE) Casework.touch(m);
        m.activeGame -= ticks;
        m.activeDay -= ticks;
    }

    /** When a sworn player was last told of a new case (null: never). */
    @Nullable
    public static Long pingedForTests(UUID player) { return Casework.PINGED.get(player); }
}
