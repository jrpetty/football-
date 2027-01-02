package com.jrpetty.mcassistant.entity;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [sports6] The teams, kept with the world: the town's own sides (its ends: the North End in blue, the South End in red,
 * the East End in gold, the West End in green) and the teams players start on their team sheet (item/TeamSheetItem,
 * client/TeamScreen): a name, two colours, a game (football, basketball, or either), its players (folk and players), who
 * plays where and who starts, and its record (played, won, drawn, lost, for and against: three points a win, one a draw).
 *
 * <p><b>Players and folk on one team.</b> A player asks a folk friend to play (it says yes if it likes the player well
 * enough and is fit to play: grown, not old, not the watch) or another player (who sees the invitation on its own sheet).
 * Positions: the keeper, defence, midfield, attack (the football), guard, forward, centre (the basketball); the starters
 * take the field, the rest wait their turn. A team's match against another side (a town's end, another team) is played on
 * the town's pitch or court like any other (Football, Basketball), the folk in it playing as the folk play and the
 * players playing for themselves; its result goes on its record.
 *
 * <p><b>Colours.</b> In a match the folk wear their side's colours (a bib in the team's colour drawn over what they wear:
 * {@link #dress}); a player wears a team bib dyed to match.
 *
 * <p><b>Skills.</b> Each folk's hand at each game, from playing it (SportSkills, kept here): its touch, its eye for a pass,
 * its shooting, its saves, its swing grow with every match and round.
 */
public final class SportTeams extends com.jrpetty.mcassistant.SavedBook {

    private static final String ID = "mc_assistant_teams";

    /** One on a team: who, a player or a folk, where it plays, whether it starts, its number. */
    public static final class Member {
        public final UUID id;
        public String name;
        public final boolean player;
        public String position = "";
        public boolean starter = true;
        public int number;

        Member(UUID id, String name, boolean player) {
            this.id = id;
            this.name = name;
            this.player = player;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", id);
            t.putString("Name", name);
            t.putBoolean("Player", player);
            t.putString("Pos", position);
            t.putBoolean("Starts", starter);
            t.putInt("No", number);
            return t;
        }

        static Member load(CompoundTag t) {
            Member m = new Member(t.getUUID("Id"), t.getString("Name"), t.getBoolean("Player"));
            m.position = t.getString("Pos");
            m.starter = t.getBoolean("Starts");
            m.number = t.getInt("No");
            return m;
        }
    }

    /** A team. */
    public static final class Team {
        public final UUID id;
        public String name;
        public int colour, colour2;
        /** "football", "basketball" or "any". */
        public String sport = "any";
        @Nullable public UUID owner;
        @Nullable public UUID town;
        public final List<Member> members = new ArrayList<>();
        public final List<UUID> invited = new ArrayList<>();
        public int played, won, drawn, lost, scored, conceded;
        public final List<String> results = new ArrayList<>();

        Team(UUID id, String name) {
            this.id = id;
            this.name = name;
        }

        public int points() { return won * 3 + drawn; }

        public boolean has(UUID u) {
            for (Member m : members) if (m.id.equals(u)) return true;
            return false;
        }

        @Nullable
        public Member member(UUID u) {
            for (Member m : members) if (m.id.equals(u)) return m;
            return null;
        }

        public String record() {
            return played + " played, " + won + " won, " + drawn + " drawn, " + lost + " lost; " + scored + " for, " + conceded + " against; "
                + points() + (points() == 1 ? " point" : " points");
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", id);
            t.putString("Name", name);
            t.putInt("Colour", colour);
            t.putInt("Colour2", colour2);
            t.putString("Sport", sport);
            if (owner != null) t.putUUID("Owner", owner);
            if (town != null) t.putUUID("Town", town);
            ListTag ms = new ListTag();
            for (Member m : members) ms.add(m.save());
            t.put("Members", ms);
            ListTag inv = new ListTag();
            for (UUID u : invited) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Id", u);
                inv.add(c);
            }
            t.put("Invited", inv);
            t.putIntArray("Rec", new int[]{ played, won, drawn, lost, scored, conceded });
            ListTag rs = new ListTag();
            for (String r : results) rs.add(net.minecraft.nbt.StringTag.valueOf(r));
            t.put("Results", rs);
            return t;
        }

        static Team load(CompoundTag t) {
            Team team = new Team(t.getUUID("Id"), t.getString("Name"));
            team.colour = t.getInt("Colour");
            team.colour2 = t.getInt("Colour2");
            team.sport = t.getString("Sport");
            team.owner = t.hasUUID("Owner") ? t.getUUID("Owner") : null;
            team.town = t.hasUUID("Town") ? t.getUUID("Town") : null;
            for (Tag x : t.getList("Members", Tag.TAG_COMPOUND)) team.members.add(Member.load((CompoundTag) x));
            for (Tag x : t.getList("Invited", Tag.TAG_COMPOUND)) team.invited.add(((CompoundTag) x).getUUID("Id"));
            int[] r = t.getIntArray("Rec");
            if (r.length == 6) { team.played = r[0]; team.won = r[1]; team.drawn = r[2]; team.lost = r[3]; team.scored = r[4]; team.conceded = r[5]; }
            for (Tag x : t.getList("Results", Tag.TAG_STRING)) team.results.add(x.getAsString());
            return team;
        }
    }

    private final Map<UUID, Team> teams = new LinkedHashMap<>();
    /** Each one's hand at the games: football, basketball, golf (experience). */
    private final Map<UUID, int[]> skills = new ConcurrentHashMap<>();
    /** Golf: each course's best round and its holes in one, by town ("Bramble 31 on day 40"). */
    private final Map<UUID, List<String>> golfBook = new ConcurrentHashMap<>();

    private static final Map<UUID, Team> LOOSE = new LinkedHashMap<>();
    private static final Map<UUID, int[]> LOOSE_SKILLS = new ConcurrentHashMap<>();
    private static final Map<UUID, List<String>> LOOSE_GOLF = new ConcurrentHashMap<>();

    public static void resetForTests() {
        SportTeams t = com.jrpetty.mcassistant.SessionReset.opening() ? null : of();
        if (t != null) { t.teams.clear(); t.skills.clear(); t.golfBook.clear(); }
        LOOSE.clear();
        LOOSE_SKILLS.clear();
        LOOSE_GOLF.clear();
    }

    @Nullable
    static SportTeams of() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return null;
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(SportTeams::new, SportTeams::load, null), ID);
    }

    static Map<UUID, Team> teams() {
        SportTeams t = of();
        return t == null ? LOOSE : t.teams;
    }

    static Map<UUID, int[]> skillMap() {
        SportTeams t = of();
        return t == null ? LOOSE_SKILLS : t.skills;
    }

    static Map<UUID, List<String>> golfMap() {
        SportTeams t = of();
        return t == null ? LOOSE_GOLF : t.golfBook;
    }

    static void changed() {
        SportTeams t = of();
        if (t != null) t.setDirty();
    }

    // ------------------------------------------------------------------ the town's own sides

    /** An end's colours: the North End blue, the South End red, the East End gold, the West End green; the Greens and the Golds theirs. */
    public static int endColour(String end) {
        String e = end.toLowerCase(Locale.ROOT);
        if (e.contains("north")) return 0x3352C0;
        if (e.contains("south")) return 0xC0302C;
        if (e.contains("east")) return 0xE0B020;
        if (e.contains("west")) return 0x2E8B3A;
        if (e.contains("green")) return 0x4CAF50;
        if (e.contains("gold")) return 0xD4A017;
        // [sportfix] A side named for its colour wears it (the Reds in red, not grey).
        if (e.contains("red")) return 0xC0302C;
        if (e.contains("blue")) return 0x2F58C8;
        if (e.contains("white")) return 0xF0F0F0;
        if (e.contains("black")) return 0x202020;
        if (e.contains("orange")) return 0xE07020;
        if (e.contains("purple")) return 0x7A3DB0;
        return 0x8A8A8A;
    }

    /** The town's team of this name (one of its ends), made the first time it is asked for. */
    public static synchronized Team townTeam(UUID village, String end) {
        for (Team t : teams().values()) if (t.owner == null && village.equals(t.town) && t.name.equals(end)) return t;
        Team t = new Team(UUID.nameUUIDFromBytes((village + "/" + end).getBytes(java.nio.charset.StandardCharsets.UTF_8)), end);
        t.town = village;
        t.colour = endColour(end);
        t.colour2 = 0xF0F0F0;
        t.sport = "any";
        teams().put(t.id, t);
        changed();
        return t;
    }

    @Nullable
    public static synchronized Team get(@Nullable UUID id) {
        return id == null ? null : teams().get(id);
    }

    /** The team (a player's) this one plays for, or null. */
    @Nullable
    public static synchronized Team teamOf(UUID member) {
        for (Team t : teams().values()) if (t.owner != null && t.has(member)) return t;
        return null;
    }

    /** Every team of a town (its ends and its players' teams), the league's order: points, goal difference, goals. */
    public static synchronized List<Team> league(@Nullable UUID village) {
        List<Team> out = new ArrayList<>();
        for (Team t : teams().values()) if (village == null || village.equals(t.town)) if (t.played > 0 || t.owner != null) out.add(t);
        out.sort(Comparator.comparingInt((Team t) -> -t.points()).thenComparingInt(t -> -(t.scored - t.conceded)).thenComparingInt(t -> -t.scored)
            .thenComparing(t -> t.name));
        return out;
    }

    /** A result on a team's record. */
    public static synchronized void result(@Nullable Team t, int scored, int conceded, String line) {
        if (t == null) return;
        t.played++;
        t.scored += scored;
        t.conceded += conceded;
        if (scored > conceded) t.won++; else if (scored < conceded) t.lost++; else t.drawn++;
        t.results.add(0, line);
        while (t.results.size() > 10) t.results.remove(t.results.size() - 1);
        changed();
    }

    // ------------------------------------------------------------------ players' teams

    /** A player starts a team: its name, its colour, its game, and itself its first player. Why not, or null. */
    @Nullable
    public static synchronized String create(ServerPlayer p, String name, int colour, String sport) {
        name = name.trim();
        if (name.length() < 2 || name.length() > 28) return "A team's name wants two to twenty-eight letters.";
        if (teamOf(p.getUUID()) != null) return "You play for a team already: leave it first.";
        for (Team t : teams().values()) if (t.name.equalsIgnoreCase(name)) return "There is a team of that name already.";
        Team t = new Team(UUID.randomUUID(), name);
        t.owner = p.getUUID();
        t.colour = colour & 0xFFFFFF;
        t.colour2 = 0xF0F0F0;
        t.sport = sport.equals("football") || sport.equals("basketball") ? sport : "any";
        Villages.Village v = Villages.nearest(p.serverLevel(), p.blockPosition(), Villages.VILLAGE_RANGE * 3);
        t.town = v == null ? null : v.id();
        Member me = new Member(p.getUUID(), p.getName().getString(), true);
        me.number = 1;
        t.members.add(me);
        teams().put(t.id, t);
        changed();
        return null;
    }

    /** A folk asked to play for a player's team: yes if it likes the player well enough and is fit to play. Its answer. */
    public static synchronized String askFolk(ServerPlayer p, VillageFolkEntity f) {
        Team t = teamOf(p.getUUID());
        if (t == null || !p.getUUID().equals(t.owner)) return "You have no team of your own to ask it onto.";
        if (t.has(f.getUUID())) return f.displayNameCap() + " plays for you already.";
        if (teamOf(f.getUUID()) != null) return f.displayNameCap() + " plays for another team.";
        if (!recruitable(f, Villages.nearest(p.serverLevel(), p.blockPosition(), Villages.VILLAGE_RANGE * 3))) {
            return FolkTalk.pick(f.getRandom(), "I'm only passing through.", "I'm not from round here. Ask one of the locals.",
                "I'll be on the road by then.", "Your town's teams are for your town's folk.", "I don't stop long enough to play for anybody.",
                "Ask me where I live. It isn't here.");
        }
        if (f.isBaby() || f.isOld() || f.stationTask() == AssistantEntity.StationTask.GUARD) {
            return FolkTalk.pick(f.getRandom(), "Me? I'm past all that.", "The watch doesn't play. Somebody has to keep an eye on things.",
                "Ask me again in a few years.", "Not with my knees.", "I'll watch, thank you.", "My running days are behind me.");
        }
        int liking = f.persona().affinity(p.getUUID());
        if (liking < 8) {
            return FolkTalk.pick(f.getRandom(), "I hardly know you.", "I'll think about it. I won't, but I'll say I will.", "Ask somebody who owes you a favour.",
                "Let's see how your lot get on first.", "I've a lot on.", "Get a few wins and ask me again.");
        }
        Member m = new Member(f.getUUID(), f.displayNameCap(), false);
        m.number = t.members.size() + 1;
        m.position = "";
        t.members.add(m);
        changed();
        f.persona().remember(f.level().getDayTime() / 24000L, "I said I'd play for " + t.name, 2);
        return FolkTalk.pick(f.getRandom(), "Go on, then. Put me down.", "I'm in. Where do you want me?", "Why not. I could do with the running.",
            "Count me in. I'll bring my own boots.", "For you? All right.", "I'll play. Don't put me in goal.");
    }

    /**
     * [sportfix] One of the town's own, to be asked onto a team: it lives here (the town's folk, not a bard or a merchant
     * passing through, nor a neighbour's visiting a friend), and it is not somebody's hired hand.
     */
    static boolean recruitable(VillageFolkEntity f, @Nullable Villages.Village v) {
        return v != null && v.id().equals(f.ownerId()) && !Visitors.is(f) && !FriendVisits.away(f) && !f.isHired() && !f.isShowcase();
    }

    /** A player asked onto a team by its owner: on the invitation list till it accepts on its own sheet. */
    public static synchronized String invitePlayer(ServerPlayer owner, UUID other) {
        Team t = teamOf(owner.getUUID());
        if (t == null || !owner.getUUID().equals(t.owner)) return "You have no team of your own.";
        if (t.has(other)) return "On the team already.";
        if (!t.invited.contains(other)) t.invited.add(other);
        changed();
        ServerPlayer o = owner.getServer() == null ? null : owner.getServer().getPlayerList().getPlayer(other);
        if (o != null) o.sendSystemMessage(Component.literal(owner.getName().getString() + " asks you to play for " + t.name
            + ". Open a team sheet to say yes.").withStyle(net.minecraft.ChatFormatting.GOLD));
        return "Asked. They'll see it on their team sheet.";
    }

    /** A player says yes to a team that asked it. */
    @Nullable
    public static synchronized String accept(ServerPlayer p, UUID teamId) {
        Team t = get(teamId);
        if (t == null || !t.invited.contains(p.getUUID())) return "That team never asked you.";
        if (teamOf(p.getUUID()) != null) return "You play for a team already: leave it first.";
        t.invited.remove(p.getUUID());
        Member m = new Member(p.getUUID(), p.getName().getString(), true);
        m.number = t.members.size() + 1;
        t.members.add(m);
        changed();
        return null;
    }

    /** Off the team (the owner leaving gives it to the next player on it, or folds it with nobody left). */
    public static synchronized String leave(ServerPlayer p) {
        Team t = teamOf(p.getUUID());
        if (t == null) return "You play for no team.";
        t.members.removeIf(m -> m.id.equals(p.getUUID()));
        if (p.getUUID().equals(t.owner)) {
            t.owner = null;
            for (Member m : t.members) if (m.player) { t.owner = m.id; break; }
            if (t.owner == null) teams().remove(t.id);
        }
        changed();
        return "You've left " + t.name + ".";
    }

    /** The owner sets a member's position (or the starter's flag). */
    public static synchronized String position(ServerPlayer owner, UUID member, String pos, boolean starter) {
        Team t = teamOf(owner.getUUID());
        if (t == null || !owner.getUUID().equals(t.owner)) return "Only the team's own captain picks the side.";
        Member m = t.member(member);
        if (m == null) return "Not on the team.";
        m.position = pos;
        m.starter = starter;
        changed();
        return m.name + (starter ? " starts" : " is on the bench") + (pos.isEmpty() ? "." : ", " + pos + ".");
    }

    /** The colours changed. */
    public static synchronized void colour(ServerPlayer owner, int colour) {
        Team t = teamOf(owner.getUUID());
        if (t == null || !owner.getUUID().equals(t.owner)) return;
        t.colour = colour & 0xFFFFFF;
        changed();
    }

    /** The positions of each game, in their order on the sheet. */
    public static List<String> positions(String sport) {
        return sport.equals("basketball") ? List.of("", "Guard", "Forward", "Centre") : List.of("", "Keeper", "Defence", "Midfield", "Attack");
    }

    // ------------------------------------------------------------------ the kit on a folk

    /** A folk in a match wears its side's colour, with its number (0 for none). */
    public static void dress(VillageFolkEntity f, int colour, int number) {
        f.showKit(colour == 0 ? 0 : ((colour & 0xFFFFFF) == 0 ? 0x010101 : colour & 0xFFFFFF) | (Math.min(99, number) & 0x7F) << 24);
    }

    public static void undress(@Nullable VillageFolkEntity f) {
        if (f != null) f.showKit(0);
    }

    // ------------------------------------------------------------------ the page

    /** The team sheet opened: the player's team, its players, the friends it could ask, the invitations, the league. */
    public static void openPage(ServerPlayer p) {
        if (p.connection == null || !p.connection.hasChannel(com.jrpetty.mcassistant.net.TeamPagePayload.TYPE)) return;   // a stand-in, or a client without the mod
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new com.jrpetty.mcassistant.net.TeamPagePayload(page(p)));
    }

    /** The page, one fact a line: "T|..." the team, "M|..." each member, "F|..." a folk friend near, "P|..." a player near,
     *  "I|..." an invitation, "L|..." a league line, "S|..." a side to challenge. */
    static String page(ServerPlayer p) {
        StringBuilder b = new StringBuilder();
        Team t = teamOf(p.getUUID());
        if (t != null) {
            b.append("T|").append(t.id).append('|').append(clean(t.name)).append('|').append(t.colour).append('|').append(t.sport).append('|')
                .append(p.getUUID().equals(t.owner) ? 1 : 0).append('|').append(clean(t.record())).append('\n');
            for (Member m : t.members) {
                b.append("M|").append(m.id).append('|').append(clean(m.name)).append('|').append(m.player ? 1 : 0).append('|').append(m.position).append('|')
                    .append(m.starter ? 1 : 0).append('|').append(m.number).append('\n');
            }
            for (String r : t.results) b.append("R|").append(clean(r)).append('\n');
        }
        for (Team x : teams().values()) if (x.invited.contains(p.getUUID())) b.append("I|").append(x.id).append('|').append(clean(x.name)).append('\n');
        ServerLevel level = p.serverLevel();
        Villages.Village v = Villages.nearest(level, p.blockPosition(), Villages.VILLAGE_RANGE * 3);
        int n = 0;
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(24))) {
            if (n >= 12 || f.isBaby() || t != null && t.has(f.getUUID())) continue;
            if (!recruitable(f, v)) continue;                              // [sportfix] the town's own folk: no bard or merchant passing through
            int like = f.persona().affinity(p.getUUID());
            b.append("F|").append(f.getUUID()).append('|').append(clean(f.displayNameCap())).append('|').append(like).append('\n');
            n++;
        }
        for (ServerPlayer o : level.players()) {
            if (o == p || o.distanceToSqr(p) > 64 * 64 || t != null && t.has(o.getUUID())) continue;
            b.append("P|").append(o.getUUID()).append('|').append(clean(o.getName().getString())).append('\n');
        }
        for (Team x : league(v == null ? null : v.id())) {
            // [sportfix] The row's fields in the order both ends know (sport/TeamRows): the sheet once read one past its end.
            b.append(com.jrpetty.mcassistant.sport.TeamRows.league(new com.jrpetty.mcassistant.sport.TeamRows.League(x.name, x.played, x.won, x.drawn,
                x.lost, x.scored, x.conceded, x.points(), x.colour))).append('\n');
        }
        if (v != null) {
            for (String end : List.of("the North End", "the South End", "the East End", "the West End")) {
                Team x = townTeam(v.id(), end);
                if (t == null || !x.id.equals(t.id)) b.append("S|").append(x.id).append('|').append(clean(x.name)).append('|').append(x.colour).append('\n');
            }
            for (Team x : teams().values()) {
                if (x.owner != null && (t == null || !x.id.equals(t.id))) b.append("S|").append(x.id).append('|').append(clean(x.name)).append('|').append(x.colour).append('\n');
            }
            b.append("V|").append(SportVenues.have(level, v.id())).append('\n');
        }
        return b.toString();
    }

    private static String clean(String s) {
        return s.replace('|', '/').replace('\n', ' ');
    }

    /** From the page (TeamActionPayload): what the player asked for, and the page again. */
    public static void act(ServerPlayer p, String action) {
        String[] a = action.split("\\|", -1);
        String said = switch (a[0]) {
            case "create" -> {
                String why = create(p, a.length > 1 ? a[1] : "", a.length > 2 ? parse(a[2], 0x3352C0) : 0x3352C0, a.length > 3 ? a[3] : "any");
                yield why == null ? "Your team is started. Ask some friends to play." : why;
            }
            case "folk" -> {
                VillageFolkEntity f = a.length > 1 && p.serverLevel().getEntity(uuid(a[1])) instanceof VillageFolkEntity x ? x : null;
                if (f == null || f.distanceToSqr(p) > 32 * 32) yield "They've wandered off.";
                String answer = askFolk(p, f);
                FolkTalk.speak(f, answer);
                yield f.displayNameCap() + ": \"" + answer + "\"";
            }
            case "player" -> a.length > 1 ? invitePlayer(p, uuid(a[1])) : "";
            case "accept" -> {
                String why = a.length > 1 ? accept(p, uuid(a[1])) : "No such team.";
                yield why == null ? "You're on the team." : why;
            }
            case "leave" -> leave(p);
            case "pos" -> a.length > 3 ? position(p, uuid(a[1]), a[2], "1".equals(a[3])) : "";
            case "colour" -> {
                colour(p, a.length > 1 ? parse(a[1], 0x3352C0) : 0x3352C0);
                yield "The colours are changed.";
            }
            case "challenge" -> a.length > 2 ? challenge(p, uuid(a[1]), a[2]) : "";
            default -> "";
        };
        if (!said.isEmpty()) p.displayClientMessage(Component.literal(said), false);
        openPage(p);
    }

    static int parse(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim()) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    static UUID uuid(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return new UUID(0, 0);
        }
    }

    /** A match against another side, now, on the town's pitch or court. What came of it. */
    public static String challenge(ServerPlayer p, UUID otherId, String sport) {
        Team mine = teamOf(p.getUUID()), other = get(otherId);
        if (mine == null) return "You need a team first.";
        if (other == null) return "No such side.";
        Villages.Village v = Villages.nearest(p.serverLevel(), p.blockPosition(), Villages.VILLAGE_RANGE * 3);
        if (v == null) return "There's no town here to play in.";
        String why = sport.equals("basketball") ? Basketball.teamMatch(p.serverLevel(), v, mine, other)
            : Football.teamMatch(p.serverLevel(), v, mine, other);
        return why == null ? "The match is on: " + mine.name + " against " + other.name + "." : why;
    }

    /** Is this one (a folk or a player) in this team's starting side? */
    static boolean starts(Team t, UUID u) {
        Member m = t.member(u);
        return m != null && m.starter;
    }

    /** The bodies of a team's starters near here (folk fit to play, players online), up to so many. */
    static List<LivingEntity> starters(ServerLevel level, Team t, net.minecraft.world.phys.Vec3 near, int most) {
        List<LivingEntity> out = new ArrayList<>();
        for (Member m : t.members) {
            if (!m.starter || out.size() >= most) continue;
            net.minecraft.world.entity.Entity e = m.player ? level.getPlayerByUUID(m.id) : level.getEntity(m.id);
            if (e instanceof LivingEntity le && le.isAlive() && le.distanceToSqr(near) < 96 * 96) {
                if (le instanceof VillageFolkEntity f && !Football.canPlay(f)) continue;
                if (le instanceof Player pl && pl.isSpectator()) continue;
                out.add(le);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ saved

    public static SportTeams load(CompoundTag tag, HolderLookup.Provider registries) {
        SportTeams s = new SportTeams();
        for (Tag x : tag.getList("Teams", Tag.TAG_COMPOUND)) {
            Team t = Team.load((CompoundTag) x);
            s.teams.put(t.id, t);
        }
        CompoundTag sk = tag.getCompound("Skills");
        for (String k : sk.getAllKeys()) {
            try {
                s.skills.put(UUID.fromString(k), sk.getIntArray(k));
            } catch (IllegalArgumentException ignored) {
                // a bad key is left out
            }
        }
        CompoundTag gb = tag.getCompound("Golf");
        for (String k : gb.getAllKeys()) {
            List<String> l = new ArrayList<>();
            for (Tag x : gb.getList(k, Tag.TAG_STRING)) l.add(x.getAsString());
            try {
                s.golfBook.put(UUID.fromString(k), l);
            } catch (IllegalArgumentException ignored) {
                // a bad key is left out
            }
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag ts = new ListTag();
        for (Team t : teams.values()) ts.add(t.save());
        tag.put("Teams", ts);
        CompoundTag sk = new CompoundTag();
        for (Map.Entry<UUID, int[]> e : skills.entrySet()) sk.putIntArray(e.getKey().toString(), e.getValue());
        tag.put("Skills", sk);
        CompoundTag gb = new CompoundTag();
        for (Map.Entry<UUID, List<String>> e : golfBook.entrySet()) {
            ListTag l = new ListTag();
            for (String s : e.getValue()) l.add(net.minecraft.nbt.StringTag.valueOf(s));
            gb.put(e.getKey().toString(), l);
        }
        tag.put("Golf", gb);
        return tag;
    }
}
