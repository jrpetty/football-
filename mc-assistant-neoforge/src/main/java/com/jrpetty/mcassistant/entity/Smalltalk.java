package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Two folk passing the time of day: a few words each, turn about, over their heads — and
 * about what is really going on: the building going up and who is building it, what the
 * village is short of, the weather, tonight's gathering, market day, each other's work,
 * family, a friend in common, how the village is getting on, a new rug at home. Each says
 * it its own way: the grumpy grumble, the cheerful exclaim, the shy hesitate.
 */
public final class Smalltalk {

    private Smalltalk() {}

    /** Three lines: the opener, the answer, the last word. */
    record Talk(String open, String answer, String last, int feel) {
        Talk(String open, String answer, String last) { this(open, answer, last, 0); }
    }

    /**
     * {@code a} starts a little conversation with {@code b}: a speaks now, b answers in a
     * moment, a has the last word. Returns whether they talked.
     */
    public static boolean chat(VillageFolkEntity a, VillageFolkEntity b, ServerLevel level) {
        if (a.isSleeping() || b.isSleeping() || a.isBaby() || b.isBaby()) return false;
        if (level.getNearestPlayer(a, 24.0) == null) return false;       // nobody to hear: no need to say it
        Talk t = topic(a, b, level);
        if (t == null) return false;
        a.getLookControl().setLookAt(b, 30.0F, 30.0F);
        b.getLookControl().setLookAt(a, 30.0F, 30.0F);
        FolkTalk.speak(a, voice(a, t.open()));
        b.sayLater(voice(b, t.answer()), 50 + a.getRandom().nextInt(20));
        if (!t.last().isEmpty()) a.sayLater(voice(a, t.last()), 110 + a.getRandom().nextInt(20));
        if (a.getRandom().nextInt(3) == 0) Manner.laugh(b);   // [individual] a laugh at it
        int feel = 1 + t.feel();                                              // [alike107] fonder for agreeing, or not, about cats
        if (feel != 0) {
            a.life().feel(b.getUUID(), b.displayNameCap(), feel);
            b.life().feel(a.getUUID(), a.displayNameCap(), feel);
        }
        return true;
    }

    @Nullable
    static Talk topic(VillageFolkEntity a, VillageFolkEntity b, ServerLevel level) {
        RandomSource r = a.getRandom();
        UUID village = a.ownerId();
        if (village == null) return null;
        List<java.util.function.Supplier<Talk>> options = new ArrayList<>();      // [alike107] put into words only once chosen: nobody has "just said" the ones that weren't
        long day = level.getDayTime() / 24000L;
        // The building going up.
        for (AssistantEntity x : Villages.folkOf(village)) {
            Job j = x.peekJob();
            if (j != null && j.type() == Job.Type.BUILD && j.arg() != null) {
                String what = Villages.spoken(j.arg().split("\\|", 2)[0]);
                String who = x == a ? "me" : x == b ? "you" : x.displayNameCap();
                if (who.equals("me")) options.add(() -> new Talk(OwnWays.line(a, "st.build.me"), OwnWays.line(b, "st.build", "what", what), OwnWays.line(a, "st.build.last")));
                else options.add(() -> new Talk(OwnWays.line(a, "st.build", "what", what), who.equals("you") ? OwnWays.line(b, "st.build.me") : OwnWays.line(b, "st.build.other", "who", who), OwnWays.line(a, "st.build.last")));
                break;
            }
        }
        // What the village is short of.
        for (Villages.Need n : Villages.needs(level, village)) {
            if (n.task() == Villages.Task.BUILD || n.task() == Villages.Task.NONE) continue;
            options.add(() -> new Talk(OwnWays.line(a, "st.short", "what", n.what()), OwnWays.line(b, "st.short.back", "folk", plural(n.task())), OwnWays.line(a, "st.short.last", "folk", plural(n.task()))));
            break;
        }
        // The election (Elections): who each of them is voting for, and why. Talked of above all else.
        String[] vote = Elections.gossip(a, b);
        if (vote != null) {
            Talk t = new Talk(vote[0], vote[1], vote[2]);
            options.add(() -> t);
            options.add(() -> t);
        }
        String[] word = PlayerLeader.gossip(a, b);           // [player-civic] the leader's promises, kept and broken
        if (word != null) options.add(() -> new Talk(word[0], word[1], word[2]));
        String[] job = MayorDuty.gossip(a, b);               // [mayorduty] the leader's ruling on one's own business
        if (job != null) options.add(() -> new Talk(job[0], job[1], job[2]));
        String[] civic = Referendums.gossip(a, b);           // [civic] the town's vote: a great work, or newcomers
        if (civic != null) options.add(() -> new Talk(civic[0], civic[1], civic[2]));
        // The weather.
        if (level.isRaining()) {
            options.add(() -> new Talk(OwnWays.line(a, "st.wet"), OwnWays.line(b, "st.wet.back"), pick(r, "Mm.", "Well.", "", "I'm going in.", "There's more coming.", "It's only water.")));
        } else if (!Clock.night(level)) {
            options.add(() -> new Talk(OwnWays.line(a, "st.dry"), OwnWays.line(b, "st.dry.back"), ""));
        }
        // Tonight.
        Gatherings.Kind tonight = Gatherings.tonight(village, day);
        if (tonight != null) {
            String at = Gatherings.describe(tonight, village);
            options.add(() -> tonight == Gatherings.Kind.VIGIL ? new Talk("Are you going to " + at + " tonight?", pick(b.getRandom(), "Of course. We all will.", "I'll be there.", "I said I would. I'll bring a light.", "I wouldn't be anywhere else."), "")
                : new Talk(OwnWays.line(a, "st.tonight", "what", at), OwnWays.line(b, "st.tonight.back"), OwnWays.line(a, "st.tonight.last")));
        }
        // Market day.
        if (Market.marketDay(village, day)) {
            options.add(() -> new Talk(OwnWays.line(a, "st.market"), OwnWays.line(b, b.purse() >= 5 ? "st.market.rich" : "st.market.poor"), OwnWays.line(a, "st.market.last")));
        }
        // Each other's work.
        if (b.stationTask() != AssistantEntity.StationTask.NONE) {
            String work = b.stationTask().work();
            options.add(() -> new Talk(OwnWays.line(a, "st.work", "work", work), OwnWays.line(b, b.veteranLevel() >= 10 ? "st.work.old" : "st.work.new"), OwnWays.line(a, "st.work.last")));
        }
        // Family.
        if (b.life().children() > 0) {
            options.add(() -> new Talk(OwnWays.line(a, "st.kids"), OwnWays.line(b, "st.kids.back"), OwnWays.line(a, "st.kids.last")));
        }
        // A friend in common.
        for (Social.Bond friend : a.life().friends()) {
            if (friend.name == null || friend.name.isEmpty() || friend.name.equals(b.displayNameCap())) continue;
            options.add(() -> new Talk(OwnWays.line(a, "st.seen", "who", friend.name), OwnWays.line(b, "st.seen.back"), OwnWays.line(a, "st.seen.last")));
            break;
        }
        // How the village is getting on.
        int content = Contentment.score(village);
        if (content < 40) {
            options.add(() -> new Talk(OwnWays.line(a, "st.low"), OwnWays.line(b, "st.low.back"), ""));
        } else if (content >= 75) {
            options.add(() -> new Talk(OwnWays.line(a, "st.high"), OwnWays.line(b, "st.high.back"), OwnWays.line(a, "st.high.last")));
        }
        // A comfort at home.
        if (b.comforts() > 0) {
            options.add(() -> new Talk(OwnWays.line(a, "st.home"), OwnWays.line(b, "st.home.back"), OwnWays.line(a, "st.home.last")));
        }
        // Comings and goings between the towns.
        String abroad = Envoys.latest(village);
        if (abroad != null) {
            options.add(() -> new Talk("Did you hear? " + capital(abroad) + ".",
                pick(r, "I did! What do you make of it?", "Never! Well I never.", "The elder knows what it's doing. I hope."),
                pick(r, "We'll see what comes of it.", "Time will tell.", "")));
        }
        // What the scouts have found.
        List<Scouts.Find> atlas = Scouts.atlas(village);
        if (!atlas.isEmpty()) {
            Scouts.Find x = atlas.get(atlas.size() - 1 - r.nextInt(Math.min(4, atlas.size())));
            if (x.kind() != Scouts.Kind.BLOCKED && x.kind() != Scouts.Kind.LAND) {
                String where = Guide.direction(a.blockPosition(), x.at());
                options.add(() -> new Talk("The scouts found " + x.label() + ", off to the " + where + ".",
                    x.kind() == Scouts.Kind.DANGER ? "I'll not be going that way, then." : x.kind() == Scouts.Kind.ORE
                        ? "The miners will be after that." : pick(r, "I'd love to see it one day.", "What a world it is out there."),
                    pick(r, "Me too.", "Brave souls, those scouts.", "")));
            }
        }
        for (String[] t : Seasons.talk(a, b, level, r)) options.add(() -> new Talk(t[0], t[1], t[2]));   // [batchB] the season, now and then
        for (String[] t : Confidence.talk(a, b, level, r)) options.add(() -> new Talk(t[0], t[1], t[2]));   // [wpb] the times: lay-offs, prices, good weeks
        for (String[] t : Pets.chat(a, b, level, r)) options.add(() -> new Talk(t[0], t[1], t[2]));      // [pets] the dog, the cat, the litter
        for (String[] t : Disasters.talk(a, b, level, r)) options.add(() -> new Talk(t[0], t[1], t[2]));   // [disasters] the fire, the flood, the drought
        for (String[] t : Library.talk(a, b, level, r)) options.add(() -> new Talk(t[0], t[1], t[2]));   // [library] the new edition, a new poem
        for (String[] t : TownSpeech.talk(a, b, level, r)) options.add(() -> new Talk(t[0], t[1], t[2]));   // [culture2] a saying, a nickname, the dish
        // [alike107] What one of them thinks of cats, and what the other does.
        if (OwnWays.live()) for (int i = 0, n = 2 + options.size() / 6; i < n; i++) options.add(() -> Views.chat(a, b));
        if (options.isEmpty()) return null;
        return options.get(r.nextInt(options.size())).get();
    }

    /** Said its own way. */
    static String voice(VillageFolkEntity f, String line) {
        if (line.isEmpty()) return line;
        Social.Life life = f.life();
        RandomSource r = f.getRandom();
        line = OwnWays.manner(f, line);                                       // [alike107]
        if (life.has(Social.Trait.GRUMPY) && r.nextInt(4) == 0) return OwnWays.line(f, "GRUMPY") + " " + line;
        if (life.has(Social.Trait.SHY) && r.nextInt(4) == 0) return OwnWays.line(f, "SHY") + " " + line;
        if (life.has(Social.Trait.CHEERFUL) && line.endsWith(".") && !line.endsWith("..") && r.nextBoolean()) return line.substring(0, line.length() - 1) + "!";
        return line;
    }

    private static String plural(Villages.Task t) {
        return switch (t) {
            case FOOD -> "farmers";
            case LOGS -> "woodcutters";
            case STONE, COAL, IRON, DIAMOND, OBSIDIAN -> "miners";
            default -> "folk";
        };
    }

    private static String pick(RandomSource r, String... options) {
        return FolkTalk.pick(r, options);
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
