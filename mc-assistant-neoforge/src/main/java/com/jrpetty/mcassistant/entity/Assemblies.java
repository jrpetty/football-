package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The village coming together: a new building opened ([square6] the morning's word goes on the board: Square),
 * the weekly feast, a wedding, a vigil, a new age celebrated, a hero honoured, the council
 * sitting, an election, a child come of age.
 *
 * <p>Each has its place and its shape. The bell is rung, and folk leave what they are doing
 * (whoever is on watch stays on watch) and walk over — the first there taking the front:
 * rows in a curve facing whoever speaks, for an assembly, an opening, an honour or an
 * election; a ring round the heart, for a feast or a celebration; seats either side of an
 * aisle, for a wedding; a small circle, for the council or a child come of age. The children
 * go to the front. Whoever leads it (the elder, mostly) stands before them and speaks, line
 * by line, and the crowd answers — a cheer, a murmur, a hush. A feast is eaten, out of the
 * stores; a celebration has fireworks, if the stores have rockets for them (the fireworks maker's: FireworkShows).
 * When it is over they linger a little, a word with whoever is beside them, and drift back
 * to their day in twos and threes.
 *
 * <p>And it is real: the morning assembly is the village's actual business that day; the
 * council's vote decides what is built next; the election decides who the elder is. None of
 * it takes the village from its work for long — a morning assembly is a minute before work
 * starts, the rest are in the evening, after it — and the watch is never called away.
 */
public final class Assemblies {

    private Assemblies() {}

    public enum Kind {
        MORNING("the morning assembly"), OPENING("an opening"), FEAST("the village feast"), WEDDING("a wedding"),
        VIGIL("a vigil"), CELEBRATION("a celebration"), HONOUR("an honouring"), COUNCIL("the council's meeting"),
        ELECTION("an election"), COMING_OF_AGE("a coming of age"), ENVOY("an envoy's audience"),
        WATCH("the changing of the watch"), FOUNDING("Founding Day"),
        REFERENDUM("the town's vote"),                          // [civic] a count at the board, or a great work opened (Referendums)
        FESTIVAL("a festival"),                                 // [batchB] the May dance, the bonfire, the fair, the harvest (Festivals)
        MEETING("the town meeting"),                         // [batchF] once a week (TownMeeting)
        PROTEST("a protest"),                                // [civic-land] the angry at the hall about the taxes (TaxUnrest)
        KNIGHTING("a knighting"),                            // [civic-land] a player dubbed before the hall (Knights)
        RALLY("a campaign speech"),                          // [featcivic] a candidate speaks in the square (Polls)
        DISSENT("a protest"),                                // [featcivic] the town's grievances against its government (Dissent)
        REVOLUTION("a rising"),                              // [featcivic] the town rises, or the watch seizes the hall (Dissent)
        CEREMONY("a ceremony");                              // [featcivic] a coronation, a congress, a change of command (Ceremonies)

        public final String label;
        Kind(String label) { this.label = label; }
    }

    enum Layout { ARC, RING, AISLE, CIRCLE }

    enum Phase { CALL, GATHER, SPEECH, MINGLE, CLOSE, DISPERSE }

    /** One line of the proceedings: who says it (null: the host), what, how the crowd takes it, and what it does. */
    record Line(@Nullable UUID by, String text, char react, @Nullable Runnable effect) {}

    static final class Assembly {
        final UUID village;
        final Kind kind;
        final String subject;
        final long day;
        BlockPos focus;
        Direction audience;
        Layout layout;
        @Nullable UUID host;
        final List<UUID> principals = new ArrayList<>();
        @Nullable Set<UUID> invited;
        Phase phase = Phase.CALL;
        long phaseAt;
        final List<Line> script = new ArrayList<>();
        int line;
        long nextLineAt;
        final List<BlockPos> seats = new ArrayList<>();
        final Map<UUID, Integer> seated = new HashMap<>();
        final Set<UUID> called = new HashSet<>();
        final Set<UUID> ate = new HashSet<>();
        final Set<UUID> chatted = new HashSet<>();
        final Map<UUID, Long> lingerUntil = new HashMap<>();
        final Map<UUID, Integer> pathAt = new HashMap<>();
        /** [lifefix] Places of their own round the edge, for those who came when the shape was full. */
        final Map<UUID, BlockPos> edge = new HashMap<>();
        int expected;
        long lastStep = -1;
        /** [fireworks] Its display: 0 not yet asked for, 1 under way (FireworkShows), 99 none (no rockets put by: a bonfire's glow). */
        int rockets;
        /** Rockets actually sent up by its display. */
        int fired;
        /** Its close has been held (what it means to the village and to all who came: once). */
        boolean closed;

        Assembly(UUID village, Kind kind, String subject, long day, BlockPos focus, Direction audience, Layout layout) {
            this.village = village;
            this.kind = kind;
            this.subject = subject;
            this.day = day;
            this.focus = focus;
            this.audience = audience;
            this.layout = layout;
        }
    }

    /** Stands in a council script for its decision, read out once the vote is taken. */
    private static final String DECISION = "\u0000decision";

    /** [townlife] How far from its place in the crowd a seat may be and still be its place. */
    private static final double AT_A_SEAT = Seats.AT_GATHERING + 1.0;

    /** What is under way in each village, and what is to come. */
    private static final Map<UUID, Assembly> NOW = new ConcurrentHashMap<>();
    private static final Map<UUID, List<Assembly>> PLANNED = new ConcurrentHashMap<>();
    private static final Map<String, Long> HELD = new ConcurrentHashMap<>();
    /** The building last opened in each village, for the curious to go and look round. */
    public record Opened(String structure, BlockPos at, long day) {}
    private static final Map<UUID, Opened> OPENED = new ConcurrentHashMap<>();

    /** What was last opened, if it was in the last couple of days. */
    @Nullable
    public static Opened lastOpened(UUID village, long day) {
        Opened o = OPENED.get(village);
        return o != null && day - o.day() <= 2 ? o : null;
    }

    /** Who built what, for the opening. */
    private static final Map<String, String> BUILDERS = new ConcurrentHashMap<>();

    /** [health320] Tests: where a town's gathering is (kind, phase, the line it is at of how many, who came of how many), or null. */
    @Nullable
    public static String stateForTests(UUID village, long now) {
        Assembly a = NOW.get(village);
        if (a == null) return null;
        StringBuilder sb = new StringBuilder(a.kind + " " + a.phase + " for " + (now - a.phaseAt) + " ticks, line " + a.line + "/" + a.script.size()
            + ", " + a.seated.size() + " of " + a.expected + " come:");
        for (Line l : a.script) sb.append(" | ").append(l.text());
        return sb.toString();
    }

    public static void resetForTests() {
        OPENED.clear();
        NOW.clear();
        PLANNED.clear();
        HELD.clear();
        BUILDERS.clear();
    }

    // ------------------------------------------------------------------ what is coming

    /** The builder of what is about to be finished (said at its opening). */
    public static void builder(UUID village, String structure, String name) {
        BUILDERS.put(village + "/" + structure, name);
    }

    /** A building is finished: it is opened this evening (or the next, if the day is over). */
    public static void opening(UUID village, String structure, BlockPos anchor, Direction facing, long gameTime) {
        if (structure.equals("fortify") || structure.equals("colony") || structure.equals("house") && Villages.headcount(village) > 20) return;
        long day = -1;                                  // the next evening there is
        int[] half = com.jrpetty.mcassistant.entity.goal.Blueprints.fullHalf(structure);
        int depth = facing.getAxis() == Direction.Axis.X ? half[0] : half[1];
        // [folk80] Before its door: a building's facing is the way its back looks, and the town had gathered behind every one it opened.
        Direction front = facing.getOpposite();
        BlockPos focus = anchor.relative(front, Math.max(3, depth + 2));
        Assembly a = new Assembly(village, Kind.OPENING, structure, day, focus, front, Layout.ARC);
        String who = BUILDERS.remove(village + "/" + structure);
        a.invited = null;
        a.principals.clear();
        PLANNED.computeIfAbsent(village, k -> new ArrayList<>()).add(a);
        if (who != null) BUILDERS.put(village + "/opening/" + structure, who);
    }

    /** A child is grown: the family and friends gather round it this evening. */
    public static void cameOfAge(UUID village, VillageFolkEntity f, @Nullable String trade) {
        long day = f.level().getDayTime() / 24000L + (f.level().getDayTime() % 24000L >= 13000L ? 1 : 0);
        BlockPos heart = f.villageCentre();
        if (heart == null) return;
        Assembly a = new Assembly(village, Kind.COMING_OF_AGE, f.displayNameCap() + "|" + (trade == null ? "" : trade), day,
            heart, Direction.SOUTH, Layout.CIRCLE);
        a.principals.add(f.getUUID());
        a.invited = null;
        PLANNED.computeIfAbsent(village, k -> new ArrayList<>()).add(a);
    }

    // ------------------------------------------------------------------ running them

    /** Once every few seconds for each village (from a folk's agenda): start what is due, and keep it moving. */
    public static void tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long now = level.getGameTime();
        WeddingDecor.tick(level, v);                     // [featfolk] a wedding's place dressed the afternoon before, and taken down after
        Assembly a = NOW.get(id);
        if (a != null) {
            step(level, a, now);
            return;
        }
        if (Raids.underAlarm(id) || Villages.headcount(id) < 3) return;
        long dayTime = level.getDayTime();
        long t = dayTime % 24000L, day = dayTime / 24000L;
        Assembly next = null;
        if (t >= 150 && t < 1400 && !held(id, Kind.MORNING, day) && TownBell.up(id, dayTime)) {   // (after the dawn bell)
            // [square6] The morning's word goes up on the board: nobody walks over for it. (The whole town stood at the
            // board at dawn, a crowd of thirty in the square every morning, before going on to its work.)
            HELD.put(id + "/" + Kind.MORNING + "/" + day, day);
            morningNotice(level, v, day);
            return;
        } else if (t >= 1400 && t < 11500) {
            VillageFolkEntity guest = Envoys.waitingAt(level, v);
            if (guest != null && guest.trip() != null && guest.trip().errand() != null) next = envoy(level, v, guest);
        } else if (t >= 11500 && t < 12100) {
            // At dusk the watch changes: the guards meet at the bell and the night's watch takes over.
            if (!held(id, Kind.WATCH, day) && guards(id) >= 2) next = watch(level, v, day);
        } else if (t >= 12100 && t < 13200) {
            // Founding Day (FoundingDay): once a year, before any other gathering that evening.
            if (FoundingDay.due(id, day) && !held(id, Kind.FOUNDING, day)) next = FoundingDay.assembly(level, v, day);
            if (next == null && !held(id, Kind.FESTIVAL, day)) next = Festivals.evening(level, v, day);   // [batchB] the year's festivals
            Gatherings.Kind tonight = Gatherings.tonight(id, day);
            if (next == null && tonight != null) next = evening(level, v, tonight, day);
            if (next == null) next = planned(id, day);
            if (next == null && day % 7 == 3 && !held(id, Kind.COUNCIL, day) && Council.members(id).size() >= 3) {
                next = council(level, v, day);
            }
            if (next == null && Elections.countsToday(id, day) && !held(id, Kind.ELECTION, day)) {
                next = election(level, v, day);
            }
            if (next == null && Referendums.gatheringDue(id, day) && !held(id, Kind.REFERENDUM, day)) next = Referendums.assembly(level, v, day);   // [civic]
            if (next == null && TownMeeting.due(id, day) && !held(id, Kind.MEETING, day)) next = TownMeeting.assembly(level, v, day);   // [batchF]
            // Rain puts off a feast, not a vigil, the council, or the count of an election.
            if (next != null && level.isRaining() && next.kind != Kind.VIGIL && next.kind != Kind.COUNCIL && next.kind != Kind.ELECTION
                && next.kind != Kind.FOUNDING && next.kind != Kind.FESTIVAL) next = null;   // (nor Founding Day: it comes once a year;
                                                                                            // [batchB] a festival minds the rain itself)
        }
        boolean several = next != null && (next.kind == Kind.OPENING || next.kind == Kind.ENVOY);
        if (next == null || held(id, next.kind, day) && !several) return;
        String key = id + "/" + next.kind + "/" + day + (several ? "/" + next.subject : "");
        if (HELD.containsKey(key)) return;                  // this envoy has been heard (or could not be) today
        HELD.put(key, day);
        if (HELD.size() > 4096) HELD.entrySet().removeIf(e -> day - e.getValue() > 3);
        next.phaseAt = now;
        NOW.put(id, next);
        step(level, next, now);
    }

    private static boolean held(UUID village, Kind kind, long day) {
        return HELD.containsKey(village + "/" + kind + "/" + day);
    }

    @Nullable
    private static Assembly planned(UUID village, long day) {
        List<Assembly> list = PLANNED.get(village);
        if (list == null || list.isEmpty()) return null;
        list.removeIf(a -> a.day >= 0 && a.day < day - 1);
        while (list.size() > 8) list.remove(0);
        for (Assembly a : list) {
            if (a.day < 0 || a.day <= day) {
                list.remove(a);
                return a;
            }
        }
        return null;
    }

    /** Move it on: ring the bell, wait for them, speak, eat, close, let them go. */
    static void step(ServerLevel level, Assembly a, long now) {
        if (a.lastStep == now) return;
        a.lastStep = now;
        if (a.kind == Kind.WEDDING) WeddingDecor.step(level, a, now);   // [featfolk] the dressing finished, the music, the walk out
        RandomSource r = level.getRandom();
        switch (a.phase) {
            case CALL -> {
                prepare(level, a);
                if (a.seats.isEmpty() || a.script.isEmpty()) {
                    com.mojang.logging.LogUtils.getLogger().info("[MCA-ASSEMBLY] {}: {} called off: {} places, {} lines", Villages.name(a.village),
                        a.kind, a.seats.size(), a.script.size());      // [life28]
                    NOW.remove(a.village);
                    return;
                }
                level.playSound(null, a.focus, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 2.0F, a.kind == Kind.VIGIL ? 0.7F : 1.0F);
                VillageFolkEntity host = host(level, a);
                if (host != null) FolkTalk.speak(host, a.kind == Kind.VIGIL ? "Come, all of you." : FolkTalk.pick(r, "Gather round, everyone!", "Come along, all!", "Over here, everybody!"));
                a.phase = Phase.GATHER;
                a.phaseAt = now;
            }
            case GATHER -> {
                if (now - a.phaseAt == 40) level.playSound(null, a.focus, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 2.0F, 1.0F);
                long wait = a.kind == Kind.MORNING ? 200 : 600;                 // [life28] the morning's: ten seconds, or most there
                int here = a.seated.size();
                if (a.expected == 0 && now - a.phaseAt > 200) { NOW.remove(a.village); return; }
                int enough = a.kind == Kind.MORNING ? a.expected * 6 / 10 : a.expected * 7 / 10;
                if (here >= Math.max(1, enough) || now - a.phaseAt > wait) {
                    a.phase = Phase.SPEECH;
                    a.phaseAt = now;
                    a.nextLineAt = now + 30;
                }
            }
            case SPEECH -> {
                if (now < a.nextLineAt) return;
                if (a.line >= a.script.size()) {
                    FireworkShows.afterSpeech(level, a);          // [fireworks] the vows said, the year read: the display, if it has one
                    a.phase = a.kind == Kind.FEAST || a.kind == Kind.CELEBRATION || a.kind == Kind.HONOUR || a.kind == Kind.FOUNDING
                        || a.kind == Kind.KNIGHTING                               // [civic-land] the cheers and the rockets
                        || a.kind == Kind.WEDDING                                 // [featfolk] the reception
                        || a.kind == Kind.CEREMONY                                // [featcivic] the new leader cheered
                        || a.kind == Kind.FESTIVAL && Festivals.mingles(a)        // [batchB] the dance, the song, the meal
                        ? Phase.MINGLE : Phase.CLOSE;
                    a.phaseAt = now;
                    return;
                }
                Line l = a.script.get(a.line++);
                if (l.effect() != null) com.jrpetty.mcassistant.Guard.run("assembly line", l.effect());
                VillageFolkEntity speaker = l.by() == null ? host(level, a)
                    : level.getEntity(l.by()) instanceof VillageFolkEntity s ? s : host(level, a);
                if (l.by() != null && Hustings.says(level, a.village, a.focus, l.by(), l.text())) speaker = null;   // [player-civic] a player's own line
                String text = l.text();
                if (DECISION.equals(text)) {
                    String d = Council.lastDecision(a.village);
                    text = d == null ? "Nothing to decide this week." : capital(d) + ".";
                }
                if (speaker != null && !text.isEmpty()) {
                    FolkTalk.speak(speaker, text);
                    speaker.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    if (!speaker.getUUID().equals(a.host)) FolkAction.play(speaker, FolkAction.Act.TALK, 60);   // [anim] a word from the floor
                }
                react(level, a, l.react(), speaker);
                a.nextLineAt = now + (a.kind == Kind.MORNING ? Math.max(40, 20 + text.length()) : Math.max(60, 40 + text.length() * 2));   // [life28]
            }
            case MINGLE -> {
                if (a.kind == Kind.CELEBRATION || a.kind == Kind.HONOUR || a.kind == Kind.FOUNDING || a.kind == Kind.KNIGHTING) {   // [civic-land]
                    // [fireworks] The display is the fireworks maker's, of the stores' own rockets, begun as the speeches
                    // ended (FireworkShows.afterSpeech); with none put by, a bonfire glow will do.
                    a.fired = Math.max(a.fired, FireworkShows.fired(a.village, level.getDayTime() / 24000L));
                    if (a.rockets >= 99 && (now - a.phaseAt) % 20 == 0) {
                        level.sendParticles(ParticleTypes.FLAME, a.focus.getX() + 0.5, a.focus.getY() + 0.3, a.focus.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.01);
                        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, a.focus.getX() + 0.5, a.focus.getY() + 1, a.focus.getZ() + 0.5, 1, 0.1, 0.1, 0.1, 0.01);
                    }
                }
                if (now - a.phaseAt > (a.kind == Kind.FEAST || a.kind == Kind.FOUNDING || a.kind == Kind.FESTIVAL ? 1200 : 700)) {   // [batchB]
                    a.phase = Phase.CLOSE;
                    a.phaseAt = now;
                }
            }
            case CLOSE -> {
                // Once, whenever the next step comes. (It was held only if a step fell on the tick the
                // close began or the one after: a gathering whose folk all stepped on one tick in four —
                // folk who came into the world together — went straight on to disperse, and nothing it
                // meant was written down.)
                if (!a.closed) {
                    a.closed = true;
                    close(level, a);
                }
                if (now - a.phaseAt > (a.kind == Kind.MORNING ? 20 : 60)) {
                    a.phase = Phase.DISPERSE;
                    a.phaseAt = now;
                    // [life28] After the morning's, straight to work: nobody lingers.
                    if (a.kind != Kind.MORNING) for (UUID u : a.seated.keySet()) a.lingerUntil.put(u, now + 60 + r.nextInt(240));
                }
            }
            case DISPERSE -> {
                if (now - a.phaseAt > (a.kind == Kind.MORNING ? 20 : 320)) NOW.remove(a.village);
            }
        }
    }

    /** How the crowd takes a line: '!' a cheer, '?' a murmur, '~' a hush, '*' a greeting back. */
    private static void react(ServerLevel level, Assembly a, char how, @Nullable VillageFolkEntity speaker) {
        if (how == ' ') return;
        RandomSource r = level.getRandom();
        int voices = 0;
        for (UUID u : a.seated.keySet()) {
            if (!(level.getEntity(u) instanceof VillageFolkEntity f) || f == speaker) continue;
            switch (how) {
                case '!' -> {
                    f.swing(r.nextBoolean() ? net.minecraft.world.InteractionHand.MAIN_HAND : net.minecraft.world.InteractionHand.OFF_HAND);
                    FolkAction.play(f, r.nextInt(3) == 0 ? FolkAction.Act.CLAP : FolkAction.Act.CHEER, 30 + r.nextInt(20));   // [anim]
                    if (r.nextInt(3) == 0 && f.onGround()) f.getJumpControl().jump();
                    if (voices < 3 && r.nextInt(3) == 0) {
                        FolkTalk.speak(f, FolkTalk.pick(r, "Hooray!", "Hear, hear!", "Well said!", "Huzzah!", "Yes!"));
                        voices++;
                    }
                    level.sendParticles(ParticleTypes.HAPPY_VILLAGER, f.getX(), f.getY() + 2.1, f.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
                }
                case '?' -> {
                    if (voices < 2 && r.nextInt(4) == 0) {
                        FolkTalk.speak(f, FolkTalk.pick(r, "Hmm.", "True enough.", "Quite right.", "About time."));
                        voices++;
                    }
                }
                case '*' -> {
                    if (voices < 3 && r.nextInt(3) == 0) {
                        FolkTalk.speak(f, FolkTalk.pick(r, "Morning!", "Good morning!", "Morning, all."));
                        voices++;
                    }
                }
                case '~' -> f.setXRot(25.0F);
                default -> { }
            }
        }
    }

    /** At the end: what it means to the village and to everybody who was there. */
    private static void close(ServerLevel level, Assembly a) {
        RandomSource r = level.getRandom();
        long day = level.getDayTime() / 24000L;
        String what = describe(a);
        if (a.kind == Kind.HONOUR || a.kind == Kind.KNIGHTING || a.kind == Kind.COMING_OF_AGE || a.kind == Kind.WEDDING) {
            for (UUID u : a.principals) {                                       // [anim] a star over the one honoured, the wed
                if (level.getEntity(u) instanceof VillageFolkEntity pf) FolkAction.mark(pf, a.kind == Kind.WEDDING ? FolkAction.Mark.HEART : FolkAction.Mark.STAR);
            }
        }
        for (UUID u : a.seated.keySet()) {
            if (!(level.getEntity(u) instanceof VillageFolkEntity f)) continue;
            if (a.kind != Kind.MORNING) f.persona().remember(day, "I was at " + what, a.kind == Kind.WEDDING || a.kind == Kind.VIGIL ? 4 : 2);
            if (a.kind == Kind.FEAST || a.kind == Kind.CELEBRATION || a.kind == Kind.HONOUR || a.kind == Kind.WEDDING
                    || a.kind == Kind.FOUNDING) {
                f.persona().feasted(day);
            }
            if (a.kind != Kind.VIGIL && a.kind != Kind.MORNING && a.kind != Kind.COUNCIL) {
                f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                if (r.nextInt(4) == 0 && f.onGround()) f.getJumpControl().jump();
            }
        }
        if (a.kind == Kind.WEDDING) {
            Gatherings.Wedding w = Gatherings.wedding(a.village);
            if (w != null) Villages.tell(a.village, day, w.names() + " were wed");
            if (w != null && level.getPlayerByUUID(w.b()) != null) PlayerFamily.wed(level, a.village, w.a(), w.b());   // [featfolk] a player's wedding
            else if (w != null && !(level.getEntity(w.b()) instanceof VillageFolkEntity)
                    && !PlayerFamily.get(a.village, w.b(), "engaged").isEmpty()) PlayerFamily.wed(level, a.village, w.a(), w.b());
            Gatherings.wed(a.village);
        }
        if (a.kind == Kind.OPENING) {
            Villages.tell(a.village, day, Villages.spoken(a.subject) + " was opened");
            OPENED.put(a.village, new Opened(a.subject, a.focus.immutable(), day));
        }
        if (a.kind == Kind.COMING_OF_AGE) Villages.tell(a.village, day, a.subject.split("\\|", 2)[0] + " was welcomed among the grown folk");
        if (a.kind == Kind.FOUNDING) FoundingDay.kept(level, a);
        if (a.kind == Kind.FESTIVAL) Festivals.closed(level, a);                          // [batchB] kept, and into the chronicle
        if (a.kind == Kind.MEETING) TownMeeting.held(level, a);      // [batchF] into the chronicle, and the books
        if (a.kind == Kind.PROTEST) TaxUnrest.closed(level, a);      // [civic-land] the signs back, into the chronicle
        if (a.kind == Kind.KNIGHTING) Knights.closed(level, a);      // [civic-land] remembered by all who saw it
        if (a.kind == Kind.RALLY) Polls.rallyClosed(level, a);       // [featcivic]
        if (a.kind == Kind.DISSENT || a.kind == Kind.REVOLUTION) Dissent.closed(level, a);   // [featcivic] the banners back, the chronicle
        if (a.kind == Kind.CEREMONY) Ceremonies.closed(level, a);    // [featcivic]
    }

    // ------------------------------------------------------------------ being there

    /** Is this folk wanted at what is under way now (so its own day waits)? */
    public static boolean attending(VillageFolkEntity f) {
        UUID village = Envoys.visiting(f) != null ? Envoys.visiting(f) : f.ownerId();
        if (village == null) return false;
        Assembly a = NOW.get(village);
        if (a == null) return false;
        if (a.phase == Phase.DISPERSE) {
            Long until = a.lingerUntil.get(f.getUUID());
            return until != null && f.level().getGameTime() < until;
        }
        return invited(a, f);
    }

    /**
     * [anim] What its body does at what it is at (FolkAction): the host speaking with its arms up, the crowd listening
     * through the speeches, the hush of a vigil and a wedding's vows, the clapping and dancing once the speeches end.
     * NONE when it is at nothing, or not yet in its place.
     */
    public static FolkAction.Act animOf(VillageFolkEntity f) {
        UUID village = f.ownerId();
        Assembly a = village == null ? null : NOW.get(village);
        if (a == null || !a.seated.containsKey(f.getUUID()) && !f.getUUID().equals(a.host)) return FolkAction.Act.NONE;
        if (!f.getNavigation().isDone()) return FolkAction.Act.NONE;
        boolean host = f.getUUID().equals(a.host);
        int pick = (int) ((f.getId() + f.level().getGameTime() / 160L) & 3);
        return switch (a.phase) {
            case SPEECH -> host ? FolkAction.Act.PREACH
                : a.kind == Kind.VIGIL ? FolkAction.Act.MOURN
                : a.kind == Kind.WEDDING || a.kind == Kind.COMING_OF_AGE || a.kind == Kind.KNIGHTING ? FolkAction.Act.LISTEN
                : a.kind == Kind.PROTEST || a.kind == Kind.DISSENT || a.kind == Kind.REVOLUTION ? FolkAction.Act.PROTEST   // [featcivic]
                : a.kind == Kind.CEREMONY && Ceremonies.kneels(a) ? FolkAction.Act.KNEEL : FolkAction.Act.LISTEN;
            case MINGLE -> a.kind == Kind.FEAST || a.kind == Kind.FESTIVAL || a.kind == Kind.FOUNDING
                ? (pick == 0 ? FolkAction.Act.CLAP : FolkAction.Act.DANCE)
                : pick == 0 ? FolkAction.Act.CHEER : pick == 1 ? FolkAction.Act.DANCE : FolkAction.Act.CLAP;
            case CLOSE -> a.kind == Kind.VIGIL ? FolkAction.Act.PRAY : FolkAction.Act.CLAP;      // [life28] the close clapped
            // [life28] Waiting for it to begin: the crowd talks among itself, a word and a listen by turns (a vigil keeps its hush).
            case CALL, GATHER -> a.kind == Kind.VIGIL || !Busywork.ENABLED ? FolkAction.Act.NONE
                : host ? FolkAction.Act.NONE : ((f.level().getGameTime() / 70L + f.getId()) & 1) == 0 ? FolkAction.Act.TALK : FolkAction.Act.LISTEN;
            default -> FolkAction.Act.NONE;
        };
    }

    static boolean invited(Assembly a, VillageFolkEntity f) {
        if (!f.isAlive() || f.isSleeping() || f.isHired() || Nether.away(f) || Drover.busy(f)) return false;
        if (f.getTarget() != null) return false;
        if (Scouts.out(f) || f.trip() != null && Envoys.visiting(f) == null) return false;    // away on the land or the road
        if (f.stationTask() == AssistantEntity.StationTask.GUARD && (Clock.night(f.level()) || Raids.underAlarm(a.village))) return false;
        if (f.isBaby() && (a.kind == Kind.COUNCIL || a.kind == Kind.ELECTION || a.kind == Kind.VIGIL)) return false;
        if (a.host != null && a.host.equals(f.getUUID())) return true;
        if (a.principals.contains(f.getUUID())) return true;
        if (Fears.shunsCrowd(f, a.kind.name())) return false;      // [individual] uneasy in a crowd: not the feast
        if (a.invited != null && !a.invited.contains(f.getUUID())) return false;
        if (!turnsOut(a, f)) return false;
        return f.blockPosition().distSqr(a.focus) < 128 * 128;
    }

    /** [lifefix] From how many folk a town's gatherings are not everybody's evening. */
    static final int TURNOUT_FROM = 16;

    /** Tests: who of this town would hear an envoy at this spot now. */
    public static Set<UUID> audienceForTests(UUID village, BlockPos at) { return audience(village, at); }

    /**
     * [lifefix] Is this one of tonight's crowd? A hamlet's wedding or feast is everybody's; a town of forty's is its friends'
     * and family's and about half the rest (the sociable more, the shy less), the others out on their own evening: a bench,
     * a drink, a bite at the café. A town of forty-odd stood in the square every evening, a wedding one night and a festival
     * the next, one body in another, and not a soul ever sat out on the benches.
     */
    static boolean turnsOut(Assembly a, VillageFolkEntity f) {
        int share = switch (a.kind) {
            case FOUNDING -> 85;
            case FEAST -> 75;
            case FESTIVAL -> 70;
            case CELEBRATION, HONOUR, VIGIL -> 60;
            case WEDDING -> 55;
            case OPENING, COMING_OF_AGE -> 50;
            default -> 100;
        };
        int folk = Villages.headcount(a.village);
        // [crowd433] No more than there is room for: a city of three hundred sent two hundred to a feast the square holds a hundred at, and
        // the rest stood in a press behind the last row. Whoever has been asked by name comes whatever the room.
        if (a.invited == null && !a.seats.isEmpty() && folk >= TURNOUT_FROM) share = Math.min(share, shareWithRoom(a.seats.size(), folk));
        if (share >= 100 || folk < TURNOUT_FROM) return true;
        for (UUID p : a.principals) if (p.equals(f.life().partner()) || f.life().affinity(p) >= 30) return true;
        if (a.host != null && f.life().affinity(a.host) >= 30) return true;
        if (f.life().has(Social.Trait.SOCIABLE)) share += 20;
        if (f.life().has(Social.Trait.SHY)) share -= 20;
        return Math.floorMod(java.util.Objects.hash(f.getUUID(), a.day, a.kind.ordinal()), 100) < share;
    }

    /** Of a town this big, how many in a hundred there is room for at a gathering of this many places. */
    public static int shareWithRoom(int places, int folk) { return 100 * Math.max(24, places * 9 / 10) / Math.max(1, folk); }

    /** How long after the bell this one sets off: at once in a village, spread over a good few seconds in a city (one a tick or so). */
    public static int setsOffAfter(int expected, int longest, UUID who) {
        int over = expected < 30 ? 0 : Math.min(longest, expected * 2);
        return over == 0 ? 0 : Math.floorMod(who.hashCode() * 31, over);
    }

    /**
     * Called every few ticks for each folk: if it is wanted at what is under way, it goes
     * there, finds a place, and takes part. True while it is busy with it.
     */
    public static boolean attend(VillageFolkEntity f, ServerLevel level) {
        UUID village = Envoys.visiting(f) != null ? Envoys.visiting(f) : f.ownerId();
        if (village == null) return false;
        Assembly a = NOW.get(village);
        if (a == null) return false;
        long now = level.getGameTime();
        step(level, a, now);
        if (a.phase == Phase.CALL) return false;
        UUID me = f.getUUID();
        // [homes79] While homes come first, whoever is at a building stays at it: a house stood half up while its builder heard
        // the morning's news.
        if (Villages.homesFirst(village) && f.peekJob() != null && f.peekJob().type() == Job.Type.BUILD && !me.equals(a.host) && !a.principals.contains(me)
            && !a.called.contains(me)) return false;
        if (a.phase == Phase.DISPERSE) return linger(f, level, a, now);
        if (!invited(a, f)) return false;
        // [econ32b] Down the works it climbs out first (the bell cleared its climb, and it walked for the hall through the
        // caves): called when it is up.
        if (!a.called.contains(me) && MineWorks.below(f)) return false;
        // [crowd433] A big town sets off over a quarter of a minute, each when it has put down what it was at: every one of two hundred
        // finding its way on the same tick held the whole world up for a third of a second.
        if (a.phase == Phase.GATHER && !a.called.contains(me) && !me.equals(a.host) && !a.principals.contains(me)
            && now - a.phaseAt < setsOffAfter(a.expected, a.kind == Kind.MORNING ? 100 : 300, me)) return false;
        if (a.called.add(me)) {
            // The bell: what it was doing waits.
            f.clearQueue();
            f.getNavigation().stop();
        }
        RandomSource r = f.getRandom();
        boolean isHost = me.equals(a.host);
        BlockPos spot;
        if (isHost) {
            spot = a.focus;
        } else if (a.principals.contains(me)) {
            spot = principalSpot(a, a.principals.indexOf(me));
        } else {
            Integer seat = a.seated.get(me);
            if (seat == null) {
                // On the way: once near enough to see where there's room, take the best place left.
                double reach = 6.0 + rowsDepth(a);
                if (f.blockPosition().distSqr(a.focus) < reach * reach) {
                    seat = freeSeat(a, f.isBaby());
                    if (seat != null) a.seated.put(me, seat);
                }
            }
            // [lifefix] The shape full (a town of forty in a square with its stores and its board in the way): a place of its own
            // round the edge, not the one spot behind the last rows the whole overflow walked to and stood in, one body in another.
            spot = seat != null ? a.seats.get(seat) : f.blockPosition().distSqr(a.focus) < (rowsDepth(a) + 8) * (rowsDepth(a) + 8)
                ? edgeSpot(level, a, f) : approach(a);
        }
        // [townlife] A seat taken by its place (Seats): the seat is its place now.
        boolean onASeat = !isHost && Seats.atGatheringNear(f, spot, AT_A_SEAT);
        double d = onASeat ? 0.0 : horizontal(f, spot);
        // [near432] As near as its walk brings it (somebody a step in, a slab's edge): its place all the same. A step short of it,
        // it was sent there again at every look for as long as the gathering lasted.
        Integer last = a.pathAt.get(me);
        if (d > 0.9 && !(d <= 2.0 && last != null && f.getNavigation().isDone())) {
            if (last == null || f.tickCount - last > 40 || f.getNavigation().isDone() && f.tickCount - last > 10) {     // [line489]
                f.walkTo(spot, a.kind == Kind.MORNING ? 0.95D : 0.8D);
                a.pathAt.put(me, f.tickCount);
            }
            f.hobbyNow = "on the way to " + describe(a);
            return true;
        }
        if (!onASeat) f.getNavigation().stop();
        f.hobbyNow = "at " + describe(a);
        f.lastLeisureTick = f.tickCount;
        // [townlife] In the crowd while it listens: a seat a step or two from its place is sat on (Seats).
        if (!isHost && !a.principals.contains(me) && (a.phase == Phase.GATHER || a.phase == Phase.SPEECH)) Seats.atGathering(f, level, spot);
        // Facing the right way: the host to the crowd, the crowd to the host.
        if (isHost) {
            BlockPos crowd = a.focus.relative(a.audience, 4);
            f.getLookControl().setLookAt(crowd.getX() + 0.5, crowd.getY() + 1.5, crowd.getZ() + 0.5);
        } else if (a.kind == Kind.WEDDING && a.principals.contains(me) && a.principals.size() == 2) {
            UUID other = a.principals.get(0).equals(me) ? a.principals.get(1) : a.principals.get(0);
            if (level.getEntity(other) instanceof VillageFolkEntity o) f.getLookControl().setLookAt(o, 30.0F, 30.0F);
        } else {
            VillageFolkEntity host = host(level, a);
            if (host != null && r.nextInt(12) != 0) f.getLookControl().setLookAt(host, 20.0F, 20.0F);
            else f.getLookControl().setLookAt(a.focus.getX() + 0.5, a.focus.getY() + 1.6, a.focus.getZ() + 0.5);
        }
        if (a.kind == Kind.WEDDING && a.principals.contains(me) && f.tickCount % 20 == 0) {
            level.sendParticles(ParticleTypes.HEART, f.getX(), f.getY() + 2.1, f.getZ(), 1, 0.2, 0.1, 0.2, 0.0);
        }
        if (a.phase == Phase.MINGLE) mingle(f, level, a, r);
        if (a.kind == Kind.VIGIL && f.tickCount % 40 == 0) {
            level.sendParticles(ParticleTypes.SMOKE, f.getX(), f.getY() + 1.9, f.getZ(), 1, 0.05, 0.05, 0.05, 0.0);
        }
        return true;
    }

    /** The feast and the celebration: eat (out of the stores), dance, raise a cup. */
    private static void mingle(VillageFolkEntity f, ServerLevel level, Assembly a, RandomSource r) {
        if (a.kind == Kind.FEAST || a.kind == Kind.FOUNDING || a.kind == Kind.FESTIVAL) {
            Perks.feasted(f, level.getDayTime() / 24000L);                                 // [perks] a Showman makes it one to remember
        }
        Kitchen.mingle(f, level, a.kind, a.village, a.subject, a.day, r);    // [kitchen] a slice of honey cake; mead or cider in the toast
        if (a.kind == Kind.FESTIVAL && Festivals.mingle(f, level, a, r)) return;          // [batchB] round the maypole, the fire, the tables
        if ((a.kind == Kind.FEAST || a.kind == Kind.FOUNDING) && !a.ate.contains(f.getUUID()) && r.nextInt(30) == 0) {
            a.ate.add(f.getUUID());
            Villages.Village v = Villages.get(a.village);
            ItemStack food = v == null ? ItemStack.EMPTY : Cuisine.feast(level, v, f);    // [culture2] the town's own dish first
            if (food.isEmpty() && v != null) food = Crafts.takeOne(level, v,
                s -> s.get(net.minecraft.core.component.DataComponents.FOOD) != null && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.SPIDER_EYE));
            if (!food.isEmpty()) {
                level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, food),
                    f.getX(), f.getEyeY(), f.getZ(), 6, 0.15, 0.1, 0.15, 0.03);
                f.playSound(SoundEvents.GENERIC_EAT, 0.6F, 0.9F + r.nextFloat() * 0.2F);
                f.heal(2.0F);
            }
        }
        if (r.nextInt(40) == 0 && !Seats.seated(f)) {                   // [townlife] not off a seat (Seats)
            if (f.onGround()) f.getJumpControl().jump();
            f.setYRot(f.getYRot() + 45.0F * (r.nextBoolean() ? 1 : -1));
            f.swing(r.nextBoolean() ? net.minecraft.world.InteractionHand.MAIN_HAND : net.minecraft.world.InteractionHand.OFF_HAND);
        }
        if (r.nextInt(160) == 0) {
            FolkTalk.speak(f, a.kind == Kind.FEAST || a.kind == Kind.FOUNDING
                ? FolkTalk.pick(r, "Pass the bread!", "To " + Villages.name(a.village) + "!", "Best feast in years.", "Another slice? Go on then.")
                : FolkTalk.pick(r, "Ooooh!", "Look at that one!", "To " + Villages.name(a.village) + "!"));
        }
        // A word with whoever is beside it.
        if (r.nextInt(300) == 0 && !a.chatted.contains(f.getUUID())) {
            VillageFolkEntity near = neighbour(f, level, a);
            if (near != null && Smalltalk.chat(f, near, level)) {
                a.chatted.add(f.getUUID());
                a.chatted.add(near.getUUID());
            }
        }
    }

    /** After it is over: a word with a neighbour, then back to its day. */
    private static boolean linger(VillageFolkEntity f, ServerLevel level, Assembly a, long now) {
        Long until = a.lingerUntil.get(f.getUUID());
        if (until == null || now >= until) return false;
        f.getNavigation().stop();
        if (!a.chatted.contains(f.getUUID()) && f.getRandom().nextInt(8) == 0) {
            VillageFolkEntity near = neighbour(f, level, a);
            a.chatted.add(f.getUUID());
            if (near != null && !a.chatted.contains(near.getUUID()) && Smalltalk.chat(f, near, level)) a.chatted.add(near.getUUID());
        }
        return true;
    }

    @Nullable
    private static VillageFolkEntity neighbour(VillageFolkEntity f, ServerLevel level, Assembly a) {
        VillageFolkEntity best = null;
        double nearest = 9.0;
        for (UUID u : a.seated.keySet()) {
            if (u.equals(f.getUUID()) || !(level.getEntity(u) instanceof VillageFolkEntity o)) continue;
            double d = o.distanceToSqr(f);
            if (d < nearest) { nearest = d; best = o; }
        }
        return best;
    }

    // ------------------------------------------------------------------ places

    private static double horizontal(VillageFolkEntity f, BlockPos p) {
        double dx = f.getX() - (p.getX() + 0.5), dz = f.getZ() - (p.getZ() + 0.5);
        return Math.sqrt(dx * dx + dz * dz);
    }

    @Nullable
    private static VillageFolkEntity host(ServerLevel level, Assembly a) {
        return a.host != null && level.getEntity(a.host) instanceof VillageFolkEntity h && h.isAlive() ? h : null;
    }

    /**
     * [lifefix] A place for one who came when every place in the shape was taken: round its edge, a row or two further out, at
     * an angle of its own (on the crowd's side of the speaker for the rows and the aisle), on open ground, a block from any
     * other's place. Kept while the gathering lasts.
     */
    static BlockPos edgeSpot(ServerLevel level, Assembly a, VillageFolkEntity f) {
        BlockPos kept = a.edge.get(f.getUUID());
        if (kept != null) return kept;
        Set<Long> used = new HashSet<>();
        for (BlockPos p : a.seats) used.add(p.asLong());
        for (BlockPos p : a.edge.values()) used.add(p.asLong());
        Direction fwd = a.audience, right = fwd.getClockWise();
        boolean all = a.layout == Layout.RING || a.layout == Layout.CIRCLE;
        double base = rowsDepth(a) + 1.6;
        int h = f.getUUID().hashCode();
        for (int tries = 0; tries < 40; tries++) {
            double turn = Math.toRadians(Math.floorMod(h + tries * 137, 360));
            double ang = all ? turn : (turn / Math.PI - 1.0) * Math.toRadians(80);   // the rows' side: within eighty degrees of the middle
            double rad = base + (tries / 8) * 1.4;
            double across = rad * Math.sin(ang), out = rad * Math.cos(ang);
            double x = a.focus.getX() + 0.5 + fwd.getStepX() * out + right.getStepX() * across;
            double z = a.focus.getZ() + 0.5 + fwd.getStepZ() * out + right.getStepZ() * across;
            BlockPos stand = standable(level, BlockPos.containing(x, a.focus.getY(), z), a.focus.getY());
            if (stand == null || used.contains(stand.asLong())) continue;
            a.edge.put(f.getUUID(), stand);
            return stand;
        }
        return approach(a);
    }

    /**
     * [lifefix] Tests: a gathering of this layout laid out round this spot with every place in it taken, and the places round
     * its edge these folk then go to; the last of the list is the spot behind the rows the overflow all made for before.
     */
    public static List<BlockPos> edgeSpotsForTests(ServerLevel level, UUID village, BlockPos focus, Direction audience, String layout,
                                                   List<VillageFolkEntity> folk) {
        Assembly a = new Assembly(village, Kind.FEAST, "test", level.getDayTime() / 24000L, focus, audience, Layout.valueOf(layout));
        Set<Long> used = new HashSet<>();
        Direction right = audience.getClockWise();
        for (double[] o : offsets(a.layout)) {
            double x = focus.getX() + 0.5 + audience.getStepX() * o[1] + right.getStepX() * o[0];
            double z = focus.getZ() + 0.5 + audience.getStepZ() * o[1] + right.getStepZ() * o[0];
            BlockPos stand = standable(level, BlockPos.containing(x, focus.getY(), z), focus.getY());
            if (stand != null && used.add(stand.asLong())) a.seats.add(stand);
        }
        for (int i = 0; i < a.seats.size(); i++) a.seated.put(new UUID(7, i), i);
        List<BlockPos> out = new ArrayList<>();
        for (VillageFolkEntity f : folk) out.add(edgeSpot(level, a, f));
        out.add(approach(a));
        return out;
    }

    /** Where those who come to it gather before they find a place: behind the last rows. */
    private static BlockPos approach(Assembly a) {
        if (a.seats.isEmpty()) return a.focus;
        return a.seats.get(Math.min(a.seats.size() - 1, a.seats.size() / 2));
    }

    private static double rowsDepth(Assembly a) {
        return switch (a.layout) {
            case ARC -> 3.0 + 1.7 * 7;
            case RING -> 4.5 + 1.9 * 4;
            case AISLE -> 3.0 + 1.4 * 7;
            case CIRCLE -> 4.0;
        };
    }

    /** The best place left: the front for the children, then the nearest the front. */
    @Nullable
    private static Integer freeSeat(Assembly a, boolean child) {
        Set<Integer> taken = new HashSet<>(a.seated.values());
        for (int i = 0; i < a.seats.size(); i++) if (!taken.contains(i)) return i;
        return null;
    }

    /** The couple before the officiant; the child in the middle of its circle. */
    private static BlockPos principalSpot(Assembly a, int i) {
        Direction right = a.audience.getClockWise();
        if (a.kind == Kind.WEDDING) return a.focus.relative(a.audience, 2).relative(right, i == 0 ? -1 : 1);
        return a.focus.relative(a.audience, 1);
    }

    /** Work out where everybody can stand: the shape, laid on the ground, wherever there is room. */
    private static void prepare(ServerLevel level, Assembly a) {
        Direction fwd = a.audience;
        Direction right = fwd.getClockWise();
        List<double[]> offsets = offsets(a.layout);
        Set<Long> used = new HashSet<>();
        used.add(a.focus.asLong());
        for (double[] o : offsets) {
            double x = a.focus.getX() + 0.5 + fwd.getStepX() * o[1] + right.getStepX() * o[0];
            double z = a.focus.getZ() + 0.5 + fwd.getStepZ() * o[1] + right.getStepZ() * o[0];
            BlockPos col = BlockPos.containing(x, a.focus.getY(), z);
            BlockPos stand = standable(level, col, a.focus.getY());
            if (stand == null || !used.add(stand.asLong())) continue;
            a.seats.add(stand);
            if (a.seats.size() >= 140) break;
        }
        BlockPos podium = standable(level, a.focus, a.focus.getY());
        if (podium != null) a.focus = podium;
        // Who leads it.
        UUID elder = Villages.elder(a.village);
        a.host = elder;
        a.host = PlayerLeader.host(a.village, a.host);                  // [player-civic] a player leads: its steward speaks for it
        if (a.kind == Kind.WATCH) {
            // The changing of the watch is the senior guard's to lead.
            VillageFolkEntity senior = null;
            for (AssistantEntity x : Villages.folkOf(a.village)) {
                if (x instanceof VillageFolkEntity g && g.stationTask() == AssistantEntity.StationTask.GUARD
                        && (senior == null || g.veteranLevel() > senior.veteranLevel())) senior = g;
            }
            if (senior != null) a.host = senior.getUUID();
        }
        if (a.kind == Kind.FOUNDING && a.host == null) a.host = FoundingDay.eldest(a.village);   // nobody leads: the eldest reads
        if (a.kind == Kind.PROTEST) TaxUnrest.prepare(level, a);     // [civic-land] the ringleader speaks; the leader called out
        if (a.kind == Kind.RALLY) Polls.prepareRally(level, a);      // [featcivic] the candidate speaks
        if (a.kind == Kind.DISSENT || a.kind == Kind.REVOLUTION) Dissent.prepare(level, a);   // [featcivic] the ringleader, the banners
        if (a.kind == Kind.CEREMONY) Ceremonies.prepare(level, a);   // [featcivic] the officiant, the one installed
        if (a.kind == Kind.COMING_OF_AGE || a.kind == Kind.OPENING || a.host == null) {
            if (a.host == null) a.host = oldest(level, a.village);
        }
        // Who is expected.
        int n = 0;
        for (AssistantEntity x : Villages.folkOf(a.village)) {
            if (x instanceof VillageFolkEntity f && invited(a, f)) n++;
        }
        a.expected = n;
        script(level, a);
    }

    @Nullable
    private static UUID oldest(ServerLevel level, UUID village) {
        VillageFolkEntity best = null;
        for (AssistantEntity x : Villages.folkOf(village)) {
            if (!(x instanceof VillageFolkEntity f) || f.isBaby()) continue;
            if (best == null || f.persona().since() < best.persona().since()) best = f;
        }
        return best == null ? null : best.getUUID();
    }

    /** The places, front first: (across, out from the front). */
    static List<double[]> offsets(Layout layout) {
        List<double[]> out = new ArrayList<>();
        switch (layout) {
            case ARC -> {
                // [lifefix] A body and a half apart along a row, the rows a step and a bit apart: room to stand, not a crush.
                for (int row = 0; row < 8; row++) {
                    double rad = 3.0 + 1.7 * row, span = Math.toRadians(62);
                    int n = Math.max(3, (int) (2 * rad * Math.sin(span) / 1.5) + 1);
                    List<double[]> rowSeats = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        double ang = -span + 2 * span * i / (n - 1);
                        rowSeats.add(new double[]{ rad * Math.sin(ang), rad * Math.cos(ang), Math.abs(ang) });
                    }
                    rowSeats.sort((p, q) -> Double.compare(p[2], q[2]));       // the middle of each row first
                    out.addAll(rowSeats);
                }
            }
            case RING -> {
                for (int ring = 0; ring < 5; ring++) {
                    double rad = 4.5 + 1.9 * ring;
                    int n = (int) (2 * Math.PI * rad / 1.6);
                    for (int i = 0; i < n; i++) {
                        double ang = 2 * Math.PI * i / n;
                        out.add(new double[]{ rad * Math.sin(ang), rad * Math.cos(ang) });
                    }
                }
            }
            case AISLE -> {
                for (int row = 0; row < 8; row++) {
                    double d = 3.0 + 1.4 * row;
                    for (int k = 0; k < 4; k++) {
                        out.add(new double[]{ -(2.0 + 1.1 * k), d });
                        out.add(new double[]{ 2.0 + 1.1 * k, d });
                    }
                }
            }
            case CIRCLE -> {
                for (double rad : new double[]{ 2.6, 3.8 }) {
                    int n = rad < 3 ? 8 : 12;
                    for (int i = 0; i < n; i++) {
                        double ang = 2 * Math.PI * i / n;
                        out.add(new double[]{ rad * Math.sin(ang), rad * Math.cos(ang) });
                    }
                }
            }
        }
        return out;
    }

    /** [stand421] Tests: {@link #standable}. */
    @Nullable
    public static BlockPos standableForTests(ServerLevel level, BlockPos col, int y) { return standable(level, col, y); }

    /** Somewhere a folk can stand on this column, near this height: a floor, room for its head, dry. */
    @Nullable
    static BlockPos standable(ServerLevel level, BlockPos col, int y) {
        if (!Arrived.at(level, col)) return null;
        for (int dy : new int[]{ 0, 1, -1, 2, -2, 3, -3 }) {
            BlockPos p = new BlockPos(col.getX(), y + dy, col.getZ());
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) continue;
            if (!level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) continue;
            if (!level.getFluidState(p).isEmpty()) continue;
            BlockPos floor = p.below();
            if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) continue;
            // [stand421] Nor on top of the furnaces, a chest, a bench or a stall's counter: round the board the bell had half a dozen of them stood
            // up on the ovens over everybody's heads.
            if (FolkWays.fitting(level.getBlockState(floor))) return null;
            return p;
        }
        return null;
    }

    // ------------------------------------------------------------------ the kinds

    @Nullable
    private static Assembly morning(ServerLevel level, Villages.Village v, long day) {
        BlockPos lectern = VillageBoards.lectern(v.id());
        Direction facing = VillageBoards.facingOf(v.id());
        Assembly a = lectern != null && facing != null
            ? new Assembly(v.id(), Kind.MORNING, "", day, lectern, facing, Layout.ARC)
            : new Assembly(v.id(), Kind.MORNING, "", day, v.centre(), Direction.SOUTH, Layout.ARC);
        return a;
    }

    /**
     * [featfolk] Where a wedding is held, and which way its aisle runs: {focus, facing}. The chapel (its door) first, now a
     * town with one marries in it; else in the courtyard before the board, once it is laid (the couple at the board, the
     * village down the aisle between the benches); else on the square. A faith that marries elsewhere (Beliefs) has it there.
     */
    static Object[] weddingSite(ServerLevel level, Villages.Village v, Gatherings.Wedding w) {
        UUID id = v.id();
        BlockPos chapel = Villages.builtAt(id, "chapel");
        Direction face = Direction.SOUTH;
        BlockPos at = v.centre().relative(Direction.NORTH, 3);
        BlockPos lectern = VillageBoards.lectern(id);
        Direction boardFacing = VillageBoards.facingOf(id);
        boolean inChapel = false;
        if (chapel != null) {
            for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(id)) {
                if (b.structure().equals("chapel")) { face = b.facing(); at = b.anchor().relative(face, 6); inChapel = true; break; }
            }
        }
        if (!inChapel && Villages.builtAt(id, "court") != null && lectern != null && boardFacing != null) {
            at = lectern;
            face = boardFacing;
        }
        BlockPos rite = Beliefs.weddingAt(level, v, w);                     // [culture2] where its faith marries
        if (rite != null) at = rite;
        return new Object[]{ at, face };
    }

    @Nullable
    private static Assembly evening(ServerLevel level, Villages.Village v, Gatherings.Kind tonight, long day) {
        UUID id = v.id();
        return switch (tonight) {
            case WEDDING -> {
                Gatherings.Wedding w = Gatherings.wedding(id);
                if (w == null || held(id, Kind.WEDDING, day)) yield null;
                Object[] site = weddingSite(level, v, w);
                WeddingDecor.plan(level, v, w);                                     // [featfolk] dressed for what the town has
                Assembly a = new Assembly(id, Kind.WEDDING, w.names(), day, (BlockPos) site[0], (Direction) site[1], Layout.AISLE);
                a.principals.add(w.a());
                a.principals.add(w.b());
                Friends.weddingGuests(level, v, w.a(), w.b(), day);              // [featlife] the couple's best friends, and their toast
                yield a;
            }
            case VIGIL -> {
                if (held(id, Kind.VIGIL, day)) yield null;
                BlockPos yard = Beliefs.vigilAt(id, Villages.builtAt(id, "graveyard"));   // [culture2] on the shore, by the cairns
                yield new Assembly(id, Kind.VIGIL, Gatherings.describe(tonight, id), day,
                    yard != null ? yard : v.centre(), Direction.SOUTH, yard != null ? Layout.ARC : Layout.RING);
            }
            case CELEBRATION -> {
                if (held(id, Kind.CELEBRATION, day)) yield null;
                BlockPos court = Villages.builtAt(id, "court");
                yield new Assembly(id, Kind.CELEBRATION, Villages.ageOf(id).label, day, court != null ? court : v.centre(), Direction.SOUTH, Layout.RING);
            }
            case HONOUR -> {
                if (held(id, Kind.HONOUR, day)) yield null;
                BlockPos lectern = VillageBoards.lectern(id);
                Direction f = VillageBoards.facingOf(id);
                yield new Assembly(id, Kind.HONOUR, Gatherings.describe(tonight, id), day,
                    lectern != null ? lectern : v.centre(), f != null ? f : Direction.SOUTH, Layout.ARC);
            }
            case FEAST -> {
                if (held(id, Kind.FEAST, day)) yield null;
                yield new Assembly(id, Kind.FEAST, "", day, v.centre(), Direction.SOUTH, Layout.RING);
            }
        };
    }

    private static Assembly council(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        // In the council chamber of the leader's hall, once there is one; else the meeting hall.
        BlockPos seat = Villages.builtAt(id, "townhall");
        BlockPos hall = seat != null ? seat : Villages.builtAt(id, "hall");
        BlockPos lectern = VillageBoards.lectern(id);
        Direction facing = VillageBoards.facingOf(id);
        BlockPos at = hall != null ? hall : lectern != null ? lectern : v.centre();
        Assembly a = new Assembly(id, Kind.COUNCIL, "", day, at, facing != null ? facing : Direction.SOUTH, Layout.CIRCLE);
        Set<UUID> members = new HashSet<>();
        for (VillageFolkEntity m : Council.members(id)) members.add(m.getUUID());
        a.invited = members;
        return a;
    }

    /**
     * [war-peace] The council called to sit as a council of war (WarAndPeace), its subject "war|&lt;the other
     * town&gt;": this evening, in the hall, its members only; or now ({@code now}, the command). Whether
     * it was set going.
     */
    static boolean councilOfWar(ServerLevel level, Villages.Village v, String subject, boolean now) {
        long day = level.getDayTime() / 24000L;
        Assembly c = council(level, v, day);
        // [war-peace] With no hall, before the board's face (WarAndPeace.councilSpot), not at its foot with half the ring behind it.
        WarAndPeace.CouncilSpot s = WarAndPeace.councilSpot(v.id());
        Assembly a = new Assembly(v.id(), Kind.COUNCIL, subject, day, s != null ? s.at() : c.focus, c.audience, c.layout);
        a.invited = c.invited;
        if (!now) {
            PLANNED.computeIfAbsent(v.id(), k -> new ArrayList<>()).add(a);
            return true;
        }
        if (NOW.containsKey(v.id())) return false;
        a.phaseAt = level.getGameTime();
        NOW.put(v.id(), a);
        step(level, a, level.getGameTime());
        return NOW.get(v.id()) == a;
    }

    /** An envoy from a neighbour is heard before the board: the village gathers to listen. */
    private static Assembly envoy(ServerLevel level, Villages.Village v, VillageFolkEntity guest) {
        UUID id = v.id();
        BlockPos lectern = VillageBoards.lectern(id);
        Direction facing = VillageBoards.facingOf(id);
        long day = level.getDayTime() / 24000L;
        Caravans.Trip trip = guest.trip();
        String from = trip == null ? "" : Villages.name(trip.from);
        Assembly a = new Assembly(id, Kind.ENVOY, from + "|" + guest.getUUID(), day, lectern != null ? lectern : v.centre(),
            facing != null ? facing : Direction.SOUTH, Layout.ARC);
        a.principals.add(guest.getUUID());
        if (Villages.headcount(id) >= TURNOUT_FROM) a.invited = audience(id, a.focus);
        return a;
    }

    /** [hands102] Near enough to the board to stroll over and listen, and how many do. */
    static final int CLOSE_BY = 40, LISTENERS = 24;

    /**
     * [hands102] Who hears an envoy, in a town past a hamlet: its council, and whoever is close by with the time for it. An envoy
     * comes in the middle of a working day, and it called in all of a town of three hundred: two hundred folk dropped their work,
     * walked in from their fields and their furnaces to hear a stranger ask for some wheat, and walked back again.
     */
    static Set<UUID> audience(UUID village, BlockPos at) {
        Set<UUID> in = new HashSet<>();
        for (VillageFolkEntity m : Council.members(village)) in.add(m.getUUID());
        int listeners = 0;
        for (AssistantEntity x : Villages.folkOf(village)) {
            if (listeners >= LISTENERS) break;
            if (!(x instanceof VillageFolkEntity f) || in.contains(f.getUUID()) || f.blockPosition().distSqr(at) > (double) CLOSE_BY * CLOSE_BY) continue;
            if (!atLeisure(f)) continue;
            in.add(f.getUUID());
            listeners++;
        }
        return in;
    }

    /** Nothing it should be doing: a child out of school, a hand off its shift or on its break, one with no trade. */
    private static boolean atLeisure(VillageFolkEntity f) {
        if (!f.isAlive() || f.isSleeping() || TownJobs.busy(f) || PostStints.busy(f) || !f.errandWords().isEmpty()) return false;
        if (f.isBaby()) return f.peekJob() == null;
        return !f.onShift() || f.onBreak() || f.lines().retired() || f.stationTask() == AssistantEntity.StationTask.NONE && f.peekJob() == null;
    }

    private static int guards(UUID village) {
        int n = 0;
        for (AssistantEntity a : Villages.folkOf(village)) if (a.stationTask() == AssistantEntity.StationTask.GUARD && !a.isBaby()) n++;
        return n;
    }

    /** The changing of the watch, before the board: the guards only. */
    private static Assembly watch(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        BlockPos at = VillageBoards.lectern(id);
        Direction facing = VillageBoards.facingOf(id);
        Assembly a = new Assembly(id, Kind.WATCH, "", day, at != null ? at : v.centre(), facing != null ? facing : Direction.SOUTH, Layout.CIRCLE);
        Set<UUID> guards = new HashSet<>();
        for (AssistantEntity x : Villages.folkOf(id)) if (x.stationTask() == AssistantEntity.StationTask.GUARD && !x.isBaby()) guards.add(x.getUUID());
        a.invited = guards;
        return a;
    }

    private static Assembly election(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        BlockPos lectern = VillageBoards.lectern(id);
        Direction facing = VillageBoards.facingOf(id);
        return new Assembly(id, Kind.ELECTION, "", day, lectern != null ? lectern : v.centre(),
            facing != null ? facing : Direction.SOUTH, Layout.ARC);
    }

    /** What is said, line by line — written from the village as it is today. */
    private static void script(ServerLevel level, Assembly a) {
        UUID id = a.village;
        String name = Villages.name(id);
        RandomSource r = level.getRandom();
        List<Line> s = a.script;
        switch (a.kind) {
            case MORNING -> {
                // [life28] Short, and back to work: a greeting, the one thing that matters most today, one piece of news,
                // tonight, and off. (It used to read out every report the town had, a grown town's ten lines and more,
                // two or three minutes off work each morning.) The rest of the news goes up on the board, not spoken.
                long dayNow = level.getDayTime() / 24000L;
                s.add(new Line(null, FolkTalk.pick(r, "Good morning, " + name + "!", "Morning, all!", "Good morning, everyone!"), '*', null));
                String building = null;
                for (AssistantEntity x : Villages.folkOf(id)) {
                    Job j = x.peekJob();
                    if (j != null && j.type() == Job.Type.BUILD && j.arg() != null) { building = HomeSites.drawing(j.arg().split("\\|", 2)[0]); break; }
                }
                String next = Villages.nextProject(id);
                String shortOf = null;
                for (Villages.Need n : Villages.needs(level, id)) {
                    if (n.task() == Villages.Task.BUILD || n.task() == Villages.Task.NONE) continue;
                    shortOf = n.what();
                    break;
                }
                if (shortOf != null) s.add(new Line(null, "We're short of " + shortOf + " — put your backs into it!", '?', null));
                else if (building != null) s.add(new Line(null, "The builders carry on with " + Villages.spoken(building) + " today.", ' ', null));
                else if (next != null) s.add(new Line(null, "Next to go up is " + Villages.spoken(next) + ".", '?', null));
                List<Line> news = new ArrayList<>();
                for (String[] rep : Envoys.reports(id)) {
                    UUID by = null;
                    try { by = UUID.fromString(rep[0]); } catch (IllegalArgumentException ignored) { }
                    news.add(new Line(by, rep.length > 1 ? rep[1] : rep[0], '?', null));
                }
                for (String found : Scouts.reports(id)) news.add(new Line(null, found, '?', null));
                for (String found : CaveDwellers.reports(id)) news.add(new Line(null, found, '?', null));   // [caves]
                for (String found : NetherRuns.reports(id)) news.add(new Line(null, found, '?', null));     // [nether]
                for (String money : Market.reports(id)) news.add(new Line(null, money, '!', null));
                Orders.Order o = Orders.current(id);
                if (o != null) news.add(new Line(null, "The orders stand: " + o.title.toLowerCase(java.util.Locale.ROOT) + ".", ' ', null));
                if (!news.isEmpty()) s.add(news.get(0));
                for (int k = 1; k < news.size(); k++) Villages.tell(id, dayNow, news.get(k).text());   // on the board, not read out
                Gatherings.Kind tonight = Gatherings.tonight(id, dayNow);
                if (tonight != null) s.add(new Line(null, "Tonight: " + Gatherings.describe(tonight, id) + ". Everyone welcome!", '!', null));
                else if (Market.daysToMarket(id, dayNow) == 0) s.add(new Line(null, "It's market day! Bring your coins to the square.", '!', null));
                s.add(new Line(null, FolkTalk.pick(r, "That's all. Off you go — and work safely!", "Right. To work, all of you!",
                    "Have a good day, everybody."), '!', null));
            }
            case OPENING -> {
                if (TownWonders.openingScript(level, a, s, r)) break;    // [culture-wonders] a town's own wonder opened, with fireworks
                String what = Villages.spoken(a.subject);
                String builder = BUILDERS.remove(id + "/opening/" + a.subject);
                s.add(new Line(null, "Friends! " + capital(what) + " is finished.", '!', null));
                if (builder != null) s.add(new Line(null, "Our thanks to " + builder + ", who built it, and to everyone who carried a stone for it.", '!', null));
                String why = Villages.whyBuild(id, a.subject);
                s.add(new Line(null, "It is " + why + ".", '?', null));
                s.add(new Line(null, "I declare " + what + " open!", '!', null));
            }
            case FEAST -> {
                s.add(new Line(null, "Another week's work done, " + name + "!", '!', null));
                s.add(new Line(null, "Eat, drink and be merry — it's all out of our own stores, and well earned!", '!', null));
            }
            case WEDDING -> {
                String[] names = a.subject.split(" and ");
                s.add(new Line(null, "We are here to see " + a.subject + " wed.", '~', null));
                if (a.principals.size() == 2) {
                    s.add(new Line(a.principals.get(0), FolkTalk.pick(r, "I will.", "With all my heart."), ' ', null));
                    s.add(new Line(a.principals.get(1), FolkTalk.pick(r, "I will!", "I do."), ' ', null));
                }
                // [featfolk] The rings, then the kiss, the petals and the bell (WeddingDecor).
                s.add(new Line(null, FolkTalk.pick(r, "The rings, if you please.", "Rings. Don't drop them.", "The rings. Mind the step.",
                    "Now the rings. Somebody has the rings.", "The rings. Slowly.", "Rings, then."), '~', () -> WeddingDecor.rings(level, a)));
                s.add(new Line(null, "Then before all of " + name + " — you are wed!", '!', null));
                s.add(new Line(null, FolkTalk.pick(r, "You may kiss. Go on.", "Kiss, then. We're all waiting.", "You may kiss. Briefly. There are children.",
                    "Seal it, then.", "Go on. Everyone's looking anyway.", "A kiss, and we can eat."), '!', () -> WeddingDecor.kiss(level, a)));
                Quilts.weddingGift(level, a, s, r);                    // [leisure] the town's gift: a patchwork quilt for their bed
            }
            case VIGIL -> {
                s.add(new Line(null, "We are here for " + a.subject.replace("a vigil for ", "") + ".", '~', null));
                s.add(new Line(null, "A good soul, and a friend to many of us.", '~', null));
                s.add(new Line(null, "Rest well.", '~', null));
            }
            case CELEBRATION -> {
                s.add(new Line(null, "Friends — today " + name + " comes into " + a.subject + "!", '!', null));
                s.add(new Line(null, "We built it with our own hands. To " + name + "!", '!', null));
            }
            case HONOUR -> {
                s.add(new Line(null, "We are here for " + a.subject.replace("a celebration for ", "") + ", a true friend of " + name + ".", '?', null));
                s.add(new Line(null, "Three cheers! Hip hip —", '!', null));
            }
            case COUNCIL -> { }                                  // written below
            case WATCH -> {
                List<UUID> guards = new ArrayList<>(a.invited == null ? Set.of() : a.invited);
                guards.remove(a.host);
                guards.sort(java.util.Comparator.comparing(UUID::toString));
                s.add(new Line(null, "The watch changes. Report.", '~', null));
                String seen = Raids.why(id) != null ? "Trouble at the walls today." : FolkTalk.pick(r, "Quiet day on the walls.",
                    "All quiet. A fox by the east gate, nothing worse.", "Nothing moving out there but the sheep.");
                if (!guards.isEmpty()) s.add(new Line(guards.get(0), seen, ' ', null));
                if (guards.size() > 1) s.add(new Line(guards.get(1), FolkTalk.pick(r, "I have the watch.", "I'll take the walls tonight."), ' ', null));
                s.add(new Line(null, FolkTalk.pick(r, "Stay sharp. Goodnight, all.", "Eyes open. The village sleeps on us."), '~', null));
            }
            case ENVOY -> {
                if (a.principals.isEmpty() || !(level.getEntity(a.principals.get(0)) instanceof VillageFolkEntity e)) return;
                Caravans.Trip t = e.trip();
                if (t == null || t.errand == null) return;
                UUID guest = e.getUUID();
                s.add(new Line(null, "We have a visitor: " + e.displayNameCap() + ", from " + Villages.name(t.from) + ".", '*', null));
                // [econ-trade] An offer of trade is bargained over before the board, round by round (TradeTalks).
                if (t.errand == Envoys.Errand.TRADE && TradeTalks.audience(level, id, e, t, s, r)) return;
                s.add(new Line(guest, Envoys.asks(t.from, id, t.errand, e, t), '?', null));
                Envoys.Answer ans = Envoys.answer(level, id, t.from, t.errand, e, t);
                s.add(new Line(null, ans.said(), ans.yes() ? '!' : '?', ans.effect()));
                s.add(new Line(guest, ans.yes() ? FolkTalk.pick(r, "Thank you! They'll be glad to hear it.", "I'll tell them at once!")
                    : FolkTalk.pick(r, "I'll take your answer home, then.", "So be it. I'll tell them."), ' ', () -> Envoys.heard(guest)));
            }
            case ELECTION -> Elections.script(level, id, s, r);
            case FOUNDING -> FoundingDay.script(level, a, s, r);
            case FESTIVAL -> Festivals.script(level, a, s, r);                             // [batchB]
            case REFERENDUM -> Referendums.script(level, a, s, r);    // [civic] the count, or the ribbon cut
            case MEETING -> TownMeeting.script(level, a, s, r);       // [batchF] the week, and the folk's say
            case PROTEST -> TaxUnrest.script(level, a, s, r);         // [civic-land] the chants, the case, the council's answer
            case KNIGHTING -> Knights.script(level, a, s, r);         // [civic-land] the deeds read, the dubbing
            case RALLY -> Polls.rallyScript(level, a, s, r);          // [featcivic] the candidate's case, the crowd's answer
            case DISSENT, REVOLUTION -> Dissent.script(level, a, s, r);   // [featcivic] the chants, the case, the answer; the rising
            case CEREMONY -> Ceremonies.script(level, a, s, r);       // [featcivic] the coronation, the congress, the command
            case COMING_OF_AGE -> {
                String[] parts = a.subject.split("\\|", -1);
                String who = parts[0];
                String trade = parts.length > 1 ? parts[1] : "";
                s.add(new Line(null, who + " is grown!", '!', null));
                if (!a.principals.isEmpty()) {
                    s.add(new Line(a.principals.get(0), trade.isEmpty() ? "I'll find my trade soon, you'll see!"
                        : "I'll be a " + trade + " — I've learned from the best!", '!', null));
                }
                s.add(new Line(null, "Welcome among the grown folk, " + who + ".", '!', null));
            }
        }
        // The council's decision, read out once the vote is taken.
        if (a.kind == Kind.COUNCIL && !WarAndPeace.councilScript(level, id, a.subject, s, r)) {   // [war-peace] or a council of war's
            s.clear();
            s.add(new Line(null, "The council is sitting.", ' ', null));
            Contentment.View view = Contentment.of(level, id);
            if (!view.bad().isEmpty()) {
                String petition = view.bad().get(0);
                s.add(new Line(null, "There are complaints: " + petition + ".", '?', () -> {
                    if (petition.contains("home") || petition.contains("bed") || petition.contains("room")) Villages.request(id, "house");
                }));
            }
            Petitions.council(level, id, s);                     // [batchF] the petitions with names enough, onto the works
            TaxBook.council(level, id, s);                       // [civic-land] the taxes taken up, and voted on
            s.add(new Line(null, "To the vote: what do we build next?", '?', () -> Council.revote(id)));
            s.add(new Line(null, DECISION, '!', null));          // read out once the vote is in (step)
            s.add(new Line(null, "So it is decided. Thank you, all.", ' ', null));
        }
    }

    /** What it is, in a few words: "the opening of the smithy". */
    public static String describe(Assembly a) {
        return switch (a.kind) {
            case OPENING -> "the opening of " + Villages.spoken(a.subject);
            case WEDDING -> "the wedding of " + a.subject;
            case VIGIL -> a.subject;
            case COMING_OF_AGE -> a.subject.split("\\|", 2)[0] + "'s coming of age";
            case ENVOY -> "the envoy from " + a.subject.split("\\|", 2)[0];
            case CELEBRATION -> "the celebration of " + a.subject;
            case HONOUR -> a.subject;
            case FESTIVAL -> Festivals.describe(a.subject);                                // [batchB] "the May dance"
            case REFERENDUM -> Referendums.describe(a);                                  // [civic] "the count", "the opening of the bridge"
            case COUNCIL -> a.subject.startsWith("war|") ? "the council of war" : a.kind.label;   // [war-peace]
            case KNIGHTING -> "the knighting of " + (a.subject.contains("|") ? a.subject.split("\\|", 2)[1] : "a friend of the town");   // [civic-land]
            case PROTEST -> "the protest at the taxes";                                          // [civic-land]
            case RALLY -> a.subject.split("\\|", 3).length > 1 ? a.subject.split("\\|", 3)[1] + "'s speech in the square" : "a campaign speech";   // [featcivic]
            case DISSENT -> "the protest in the square";                                         // [featcivic]
            case REVOLUTION -> "the rising at the hall";                                          // [featcivic]
            case CEREMONY -> Ceremonies.describe(a);                                              // [featcivic]
            default -> a.kind.label;
        };
    }

    /** [civic-land] Begin this one now (a protest, a knighting), if nothing else is under way. Whether it began. */
    static boolean beginNow(ServerLevel level, Assembly a) {
        if (NOW.containsKey(a.village)) return false;
        HELD.put(a.village + "/" + a.kind + "/" + a.day + "/" + a.subject, a.day);
        a.phaseAt = level.getGameTime();
        NOW.put(a.village, a);
        step(level, a, level.getGameTime());
        return NOW.get(a.village) == a;
    }

    /** [batchD] What is under way (its kind, phase, focus, the way the crowd faces), for the band (Music); null if nothing. */
    @Nullable
    static Assembly underWay(UUID village) {
        return NOW.get(village);
    }

    /** [police] The gathering under way in a town, or null: the watch on event duty posts itself round it (Incidents.eventPost). */
    @Nullable
    static Assembly current(UUID village) {
        return NOW.get(village);
    }

    /** For the board: what is under way, or null. */
    @Nullable
    public static String now(UUID village) {
        Assembly a = NOW.get(village);
        return a == null ? null : describe(a);
    }

    /** For the board: what is planned for this evening (openings, comings of age). */
    public static List<String> planned(UUID village) {
        List<String> out = new ArrayList<>();
        List<Assembly> list = PLANNED.get(village);
        if (list != null) for (Assembly a : list) out.add(describe(a));
        return out;
    }

    /** For the tests: the phase of what is under way, how many have found a place, and the line reached. */
    public static String debug(UUID village) {
        Assembly a = NOW.get(village);
        return a == null ? "none" : a.kind + " " + a.phase + " seated=" + a.seated.size() + "/" + a.expected
            + " seats=" + a.seats.size() + " line=" + a.line + "/" + a.script.size();
    }

    /** For the tests: {phase, seated, expected, line, lines, seats}, or null when nothing is under way. */
    @Nullable
    public static int[] progress(UUID village) {
        Assembly a = NOW.get(village);
        return a == null ? null : new int[]{ a.phase.ordinal(), a.seated.size(), a.expected, a.line, a.script.size(), a.seats.size() };
    }

    /**
     * [square6] The morning's word, on the board instead of read out to a crowd: what matters most today, the news, tonight.
     * Folk go straight from home to their work. The lines it put up.
     */
    static List<String> morningNotice(ServerLevel level, Villages.Village v, long day) {
        Assembly a = morning(level, v, day);
        script(level, a);
        List<String> out = new ArrayList<>();
        for (int k = 1; k < a.script.size() - 1; k++) {                 // (not the greeting, nor the "off you go")
            String text = a.script.get(k).text();
            if (text == null || text.startsWith("\u0000")) continue;
            Villages.tell(v.id(), day, text);
            out.add(text);
        }
        return out;
    }

    /** [life28] Tests: the morning's word given now ([square6] on the board: no gathering). Whether anything went up. */
    public static boolean morningForTests(ServerLevel level, Villages.Village v) {
        HELD.put(v.id() + "/" + Kind.MORNING + "/" + level.getDayTime() / 24000L, level.getDayTime() / 24000L);
        return !morningNotice(level, v, level.getDayTime() / 24000L).isEmpty();
    }

    /** Start one now (the tests, and /village gather). */
    public static boolean startNow(ServerLevel level, Villages.Village v, Kind kind) {
        long day = level.getDayTime() / 24000L;
        Assembly a = switch (kind) {
            case COUNCIL -> council(level, v, day);
            case ELECTION -> election(level, v, day);
            case FEAST -> new Assembly(v.id(), Kind.FEAST, "", day, v.centre(), Direction.SOUTH, Layout.RING);
            case WEDDING -> evening(level, v, Gatherings.Kind.WEDDING, day);              // [featfolk] the tests
            case FOUNDING -> FoundingDay.assembly(level, v, day);
            case FESTIVAL -> Festivals.calledNow(level, v, day);                           // [batchB] Festivals.callNow
            case REFERENDUM -> Referendums.assembly(level, v, day);   // [civic]
            case MEETING -> TownMeeting.assembly(level, v, day);       // [batchF]
            default -> null;
        };
        if (a == null) return false;
        a.phaseAt = level.getGameTime();
        NOW.put(v.id(), a);
        step(level, a, level.getGameTime());
        return NOW.get(v.id()) == a;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
