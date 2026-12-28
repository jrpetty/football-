package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.DetectiveConfig;
import com.jrpetty.mcassistant.block.ClueBlock;
import com.jrpetty.mcassistant.block.CrimeTapeBlock;
import com.jrpetty.mcassistant.block.EvidenceMarkerBlock;
import com.jrpetty.mcassistant.detective.Facts;
import com.jrpetty.mcassistant.detective.Lines;
import com.jrpetty.mcassistant.item.DetectiveItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [detective] A case worked, by the watch when nobody else does.
 * <ul>
 * <li><b>Reported</b>: by a witness who ran to the watch, the victim missing its things, a body found. On the board at
 *     once; the crier calls it; the watch assigns a guard (or the constable).</li>
 * <li><b>The scene</b>: for anything violent or a break-in, the watch strings tape round the spot and stands a numbered
 *     marker by each trace; the curious gather at the tape and talk; a healer (or the guard) examines a body as coroner,
 *     the cause and the hour; the body stays till then, then goes to its funeral; the tape comes down when it's done.</li>
 * <li><b>The watch's own work</b>, if no player has taken the case: its guard goes clue by clue, writing up each as it
 *     finds it ("Found muddy boot prints leading east"), asks after the witnesses, and once the clues leave a few,
 *     questions them; the guilty one gives itself away as it would to a player, and is arrested. A case it cannot narrow
 *     goes cold. A player can take any case over at the board; the watch then leaves it to them.</li>
 * <li><b>The court</b>: the morning after an arrest, the council weighs the evidence (clues found, a strong one double, a
 *     confession most of all): guilty, and the sentence by the crime (paying back and a fine, days in the cells, and for a
 *     killing banishment); or not, and the accused goes free.</li>
 * </ul>
 */
final class Casework {

    private Casework() {}

    /** What a folk is doing for a case: walking to a clue, gathering at the tape, coming to examine a body. */
    record Errand(int caseId, String kind, BlockPos to, int until) {}

    static final Map<UUID, Errand> ERRANDS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> PATHED = new ConcurrentHashMap<>();
    static volatile boolean hurry;

    static void resetForTests() {
        ERRANDS.clear();
        PATHED.clear();
        BOARD_LOOKED.clear();
        hurry = false;
    }

    // ------------------------------------------------------------------ the round

    static void round(ServerLevel level) {
        long game = level.getGameTime();
        for (Mystery m : Detective.all()) {
            Villages.Village v = Villages.get(m.village);
            if (v != null ? !v.dim().equals(level.dimension()) : level.dimension() != net.minecraft.world.level.Level.OVERWORLD) continue;   // another world's case: its own round
            if (!m.status.current()) {
                // [crimescene] cleaned up when its while is up, or at once if the clock has been set back before it closed
                if (m.cleanAt > 0 && (level.getDayTime() >= m.cleanAt || level.getDayTime() < m.closedAt
                    || m.cleanGame > 0 && level.getGameTime() >= m.cleanGame)) clean(level, m);
                continue;
            }
            if (v == null) continue;
            if (m.jcase > 0 && PlayerSuspects.sync(level, v, m)) { Scene.tick(level, m); continue; }   // [suspects] the court has the player
            if (m.investigatorPlayer && (m.status == Mystery.Status.OPEN || m.status == Mystery.Status.SUSPECT)) idle(level, v, m);   // [crimefix]
            Scene.tick(level, m);                                                 // [crimescene] the lid, the trampling, the weather
            if (!m.was.isEmpty() && level.getDayTime() / 24000L - m.time / 24000L >= Scene.RELEASE_DAYS && m.status != Mystery.Status.COURT
                && m.status != Mystery.Status.ARREST) {
                Detective.note(m, null, "The scene at " + m.place + " has been released. The case stays open on the board.", true);
                clean(level, m);
            }
            if (m.reported) hangBoard(level, v);
            if (!m.reported) {
                if (m.watchNext > 0 && game >= m.watchNext) report(level, v, m, m.kind == Mystery.Kind.MURDER ? "a passer-by" : m.victimName.isEmpty() ? "the stallholder" : m.victimName);
                continue;
            }
            if (m.investigator == null) assign(level, v, m);
            scene(level, v, m);
            if (m.status == Mystery.Status.ARREST || m.status == Mystery.Status.COURT) { court(level, v, m, false); continue; }
            if (DetectiveConfig.watchSolves() && !m.investigatorPlayer) watch(level, v, m);
            if (m.status == Mystery.Status.SUSPECT) arrestNamed(level, v, m);
        }
    }

    /** It is known: on the board, called by the crier, and handed to the watch. */
    static void report(ServerLevel level, Villages.Village v, Mystery m, String by) {
        if (m.reported) return;
        m.reported = true;
        m.reportedAt = level.getDayTime();
        m.reportedGame = level.getGameTime();
        m.watchNext = level.getGameTime() + pause(1200);
        by = Reporting.mystery(level, v, m, by);                     // [reporting] a real folk walks up to the police with it
        for (Mystery.Clue c : m.clues) {
            if (c.holder == null || c.found) continue;
            Mystery.Sighting s = m.sighting(c.holder);
            if (s != null && (s.player || s.told)) Breadcrumbs.found(level, m, c, s.player ? level.getServer().getPlayerList().getPlayer(s.who) : Civics.find(level, s.who));
        }
        Detective.note(m, null, cap(m.what()) + " at " + m.place + ". Reported by " + by + ".", true);
        // [crimescene] The report says when (the victim knows when it last had its things): the hour is on the books. A body's
        // hour is the coroner's to give.
        if (m.kind != Mystery.Kind.MURDER) {
            for (Mystery.Clue c : m.clues) if ((c.kind.equals("hour") || c.kind.equals("wound") || c.kind.equals("note") && c.at == null && c.holder == null) && !c.found) Breadcrumbs.found(level, m, c, null);
        } else {
            for (Mystery.Clue c : m.clues) if (c.kind.equals("note") && c.at == null && c.holder == null && !c.found) Breadcrumbs.found(level, m, c, null);   // [suspects] the watch knew the motive
        }
        Villages.tell(v.id(), level.getDayTime() / 24000L, m.title() + ": " + m.what());
        ping(level, v, m);                                                        // [crimefix] the sworn in town hear of it
        Detective.changed();
    }

    // ------------------------------------------------------------------ [crimefix] the sworn told of a new case

    /** By player: the game time a sworn player was last told of a new case (one ping in two minutes at most). */
    static final Map<UUID, Long> PINGED = new ConcurrentHashMap<>();
    static final long PING_GAP = 2400;

    static final String[] PINGS = {
        "The watch has a new one: {what} at {place}.",
        "New on the crime board: {what} at {place}.",
        "Another for the board: {what} at {place}.",
        "Word from the watch house: {what} at {place}.",
        "The crime board's grown by one: {what} at {place}.",
        "Something for the watch: {what} at {place}. It's on the board.",
    };

    /**
     * A new case: a short word to every sworn constable of the town who is online and in it (not one a folk is already
     * walking up to with it), at most one in two minutes each, so a busy night isn't a wall of chat.
     */
    static void ping(ServerLevel level, Villages.Village v, Mystery m) {
        if (level.getServer() == null) return;
        long game = level.getGameTime();
        String line = Lines.fill(Lines.pick(new Random(m.id), PINGS), "what", m.kind.word, "place", m.place);
        for (net.minecraft.server.level.ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            if (p.level() != level || !PlayerLaw.sworn(v.id(), p.getUUID())) continue;
            Villages.Village here = Villages.nearest(level, p.blockPosition(), 160);
            if (here == null || !here.id().equals(v.id()) || toldBy(v, m, p.getUUID())) continue;
            Long last = PINGED.get(p.getUUID());
            if (last != null && game >= last && game - last < PING_GAP) continue;
            PINGED.put(p.getUUID(), game);
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal(line).withStyle(net.minecraft.ChatFormatting.GOLD));
        }
    }

    /** Is a folk already on its way to tell this player of this case (Reporting's walk-up)? */
    private static boolean toldBy(Villages.Village v, Mystery m, UUID player) {
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f)) continue;
            Incidents.Task t = Incidents.task(f);
            if (t != null && t.kind == Incidents.Kind.REPORT && t.mystery && t.caseId == m.id && player.equals(t.player)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ [crimefix] a player's case left lying

    /** A player's case with no work on it for two game days, or its player away this long (ten minutes), goes back to the watch. */
    static final long IDLE = 48000L, AWAY = 12000L;

    static final String[] HANDED_BACK = {
        "Handed back to the watch: {why}.",
        "The watch takes the case back from {name}: {why}.",
        "Back on the watch's desk. {name} had it, but {why}.",
        "The watch picks this one up again; {why}.",
        "Returned to the watch, {why}. Somebody has to work it.",
        "{name}'s name comes off the case: {why}. The watch has it now.",
    };

    static final String[] HANDED_BACK_TOLD = {
        "Case {id} ({title}) has gone back to the watch. You can take it up again at the board.",
        "The watch has taken back case {id} ({title}). Nobody had heard from you on it.",
        "Case {id} ({title}) is the watch's again. The board still has it, if you want it back.",
        "Case {id} ({title}): the watch got tired of waiting and took it back.",
        "You've been taken off case {id} ({title}). It's on the board if you want it.",
        "Case {id} ({title}) went back to the watch while you were elsewhere.",
    };

    /** Work on the case by its player investigator (a note, a clue, a question, the board): the clock starts again. */
    static void touch(Mystery m) {
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        m.activeGame = server.overworld().getGameTime();
        m.activeDay = server.overworld().getDayTime();
        m.offlineSince = -1;
    }

    static void idle(ServerLevel level, Villages.Village v, Mystery m) {
        if (m.investigator == null) return;
        long game = level.getGameTime(), day = level.getDayTime();
        if (m.activeGame == Long.MIN_VALUE || m.activeDay == Long.MIN_VALUE || m.activeGame > game || m.activeDay > day) { m.activeGame = game; m.activeDay = day; }
        boolean online = level.getServer() != null && level.getServer().getPlayerList().getPlayer(m.investigator) != null;
        if (online) m.offlineSince = -1;
        else if (m.offlineSince < 0 || m.offlineSince > game) m.offlineSince = game;
        long quiet = Math.max(game - m.activeGame, day - m.activeDay);
        String why = quiet >= IDLE ? "two days without a word from " + m.investigatorName
            : m.offlineSince >= 0 && game - m.offlineSince >= AWAY ? m.investigatorName + " has been away too long" : null;
        if (why != null) handBack(level, m, why);
    }

    /** The case off its player and back to the watch, with a note, and a word to the player (now, or when next online). */
    static void handBack(ServerLevel level, Mystery m, String why) {
        UUID who = m.investigator;
        String name = m.investigatorName;
        Random r = new Random(m.id * 31L + level.getGameTime());
        m.investigator = null;
        m.investigatorName = "";
        m.investigatorPlayer = false;
        m.activeGame = m.activeDay = Long.MIN_VALUE;
        m.offlineSince = -1;
        m.watchNext = level.getGameTime() + pause(1200);
        if (who != null) {
            CompoundTag pl = Detective.player(who);
            if (pl.getInt("working") == m.id) pl.remove("working");
            Detective.mail(who, Lines.fill(Lines.pick(r, HANDED_BACK_TOLD), "id", String.valueOf(m.id), "title", m.title()));
        }
        Detective.note(m, null, Lines.fill(Lines.pick(r, HANDED_BACK), "why", why, "name", name), true);
        Detective.changed();
    }

    /** By town: the day the watch last looked for a board to hang. */
    private static final Map<UUID, Long> BOARD_LOOKED = new ConcurrentHashMap<>();

    /**
     * The watch hangs a Crime Board in its watch house if there's none: on an inside wall at head height, nothing in front
     * of it, out of the stores' planks and paper. Once a day a town at most.
     */
    /** [organic] A crime board put together of its recipe's makings out of the stores (five planks, two paper, a red dye, a
     *  string), all or none. ([health380] Six planks were asked and taken: the recipe has five.) */
    private static boolean boardOfMakings(ServerLevel level, Villages.Village v) {
        java.util.function.Predicate<net.minecraft.world.item.ItemStack> planks = s -> s.is(net.minecraft.tags.ItemTags.PLANKS);
        if (Market.stock(level, v.id(), planks) < 5 || Market.stock(level, v.id(), s -> s.is(net.minecraft.world.item.Items.PAPER)) < 2
            || Market.stock(level, v.id(), s -> s.is(net.minecraft.world.item.Items.RED_DYE)) < 1
            || Market.stock(level, v.id(), s -> s.is(net.minecraft.world.item.Items.STRING)) < 1) return false;
        return TownWork.take(level, v, planks, 5) && TownWork.take(level, v, s -> s.is(net.minecraft.world.item.Items.PAPER), 2)
            && TownWork.take(level, v, s -> s.is(net.minecraft.world.item.Items.RED_DYE), 1)
            && TownWork.take(level, v, s -> s.is(net.minecraft.world.item.Items.STRING), 1);
    }

    static void hangBoard(ServerLevel level, Villages.Village v) {
        long day = level.getDayTime() / 24000L;
        Long last = BOARD_LOOKED.get(v.id());
        if (last != null && last == day) return;
        BOARD_LOOKED.put(v.id(), day);
        BlockPos wh = Villages.builtAt(v.id(), WatchHouse.STRUCTURE);
        if (wh == null || !Arrived.at(level, wh)) return;
        for (BlockPos p : BlockPos.betweenClosed(wh.offset(-10, -2, -10), wh.offset(10, 5, 10))) {
            if (level.getBlockState(p).getBlock() instanceof com.jrpetty.mcassistant.block.CrimeBoardBlock) return;
        }
        BlockPos spot = null;
        Direction facing = null;
        for (BlockPos p : BlockPos.betweenClosed(wh.offset(-7, 0, -7), wh.offset(7, 3, 7))) {
            if (!level.getBlockState(p).isAir() || level.canSeeSky(p)) continue;
            BlockState under = level.getBlockState(p.below()), under2 = level.getBlockState(p.below(2));
            boolean headHeight = under.isAir() && under2.isFaceSturdy(level, p.below(2), Direction.UP);   // a floor, a free cell, then the board
            if (!headHeight) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos wall = p.relative(d.getOpposite()), front = p.relative(d), frontLow = front.below();
                if (!level.getBlockState(wall).isCollisionShapeFullBlock(level, wall)) continue;
                if (!level.getBlockState(front).isAir() || !level.getBlockState(frontLow).isAir()) continue;   // nothing in front: no door, no walkway blocked
                spot = p.immutable();
                facing = d;
                break;
            }
            if (spot != null) break;
        }
        if (spot == null) return;
        // [organic] A board the stores have, or one made at the bench by its recipe (planks, paper, red dye, string), or none yet.
        if (!TownWork.makeOrTake(level, v, DetectiveItems.CRIME_BOARD_ITEM.get()) && !boardOfMakings(level, v)) return;
        level.setBlock(spot, DetectiveItems.CRIME_BOARD.get().defaultBlockState().setValue(com.jrpetty.mcassistant.block.CrimeBoardBlock.FACING, facing), 3);
        Police.log(v.id(), level.getDayTime(), "board", "The watch hung a Crime Board in the watch house", null, 0);
    }

    /** A witness told the watch what it saw (Panic's run to the watch; the watch asking about). */
    static void witnessTold(ServerLevel level, Mystery m, VillageFolkEntity w) {
        for (Mystery.Clue c : m.clues) if (w.getUUID().equals(c.holder) && c.kind.equals("witness") && !c.found) Breadcrumbs.found(level, m, c, w);
    }

    static long pause(long ticks) {
        return hurry ? Math.max(20, ticks / 100) : ticks;
    }

    /** The town's constable if it has one, else the guard nearest the scene, else nobody yet (the watch's book keeps it). */
    static void assign(ServerLevel level, Villages.Village v, Mystery m) {
        VillageFolkEntity g = WatchHouse.nearestGuard(level, v, m.where, 200.0, null);
        if (g == null) return;
        m.investigator = g.getUUID();
        m.investigatorName = g.displayNameCap();
        m.investigatorPlayer = false;
        Detective.note(m, g, Lines.fill(Lines.pick(new Random(m.id), Lines.WATCH_TAKES), "by", g.displayNameCap()), true);
    }

    // ------------------------------------------------------------------ the scene

    static void scene(ServerLevel level, Villages.Village v, Mystery m) {
        boolean wants = m.kind.violent() || m.kind == Mystery.Kind.BURGLARY || m.kind == Mystery.Kind.VANDALISM;
        // [crimescene] Since the report, by the clock; a clock set back before it (an operator's /time) counts as time gone by.
        // (In game ticks where it is known: a server with the day clock stopped still sees time go by.)
        long since = m.reportedGame >= 0 ? level.getGameTime() - m.reportedGame : level.getDayTime() - m.reportedAt;
        if (since < 0) since = Long.MAX_VALUE / 2;
        if (wants && !m.taped && since > (hurry ? 20 : 400)) tape(level, m);
        if (m.kind == Mystery.Kind.MURDER && !m.coronerDone) {
            BodyEntity body = body(level, m);
            if (body != null) {
                VillageFolkEntity healer = healer(level, v, m);
                if (healer != null && !ERRANDS.containsKey(healer.getUUID())) {
                    ERRANDS.put(healer.getUUID(), new Errand(m.id, "coroner", body.blockPosition(), healer.tickCount + 1800));
                }
            } else if (since > 6000) {
                m.coronerDone = true;
            }
        }
        // The curious gather at the tape for the first hours.
        if (m.taped && since < 5000 && level.getRandom().nextInt(6) == 0) onlookers(level, v, m);
    }

    /** Tape round the spot (or across the way in), lanterns on its corners, markers by the traces (Scene.cordon). */
    static void tape(ServerLevel level, Mystery m) {
        Scene.cordon(level, m);
        VillageFolkEntity g = m.investigator == null ? null : Civics.find(level, m.investigator);
        Detective.note(m, g, "Scene taped off at " + m.place + (m.markers.isEmpty() ? "." : "; " + m.markers.size() + " markers down."), true);
        Detective.changed();
    }

    /** Open ground at or near this spot (not inside a wall, not over water), or null. */
    @Nullable
    static BlockPos ground(ServerLevel level, BlockPos at) {
        BlockPos.MutableBlockPos p = at.mutable().move(0, 2, 0);
        for (int i = 0; i < 6; i++) {
            BlockState under = level.getBlockState(p.below());
            if (Scene.open(level, p) && ClueBlock.firm(level, p.below())) return p.immutable();
            if (!level.getBlockState(p).getFluidState().isEmpty()) return null;   // never over water
            p.move(0, -1, 0);
        }
        return null;
    }

    /** Up to four of the curious walk over and stand at the tape. */
    static void onlookers(ServerLevel level, Villages.Village v, Mystery m) {
        int have = 0;
        for (Errand e : ERRANDS.values()) if (e.caseId() == m.id && e.kind().equals("look")) have++;
        if (have >= 4 || m.tape.isEmpty()) return;
        Random r = new Random();
        for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, new net.minecraft.world.phys.AABB(m.where).inflate(40),
                o -> o.isAlive() && !o.isBaby() && !o.isSleeping() && !o.isShowcase() && !ERRANDS.containsKey(o.getUUID()) && !Panic.panicking(o)
                    && o.stationTask() != AssistantEntity.StationTask.GUARD && !m.culprits.contains(o.getUUID()))) {
            if (have >= 4) break;
            if (r.nextInt(3) != 0) continue;
            BlockPos spot = m.tape.get(r.nextInt(m.tape.size()));
            BlockPos outside = spot.offset(Integer.signum(spot.getX() - m.where.getX()), 0, Integer.signum(spot.getZ() - m.where.getZ()));
            ERRANDS.put(o.getUUID(), new Errand(m.id, "look", outside, o.tickCount + 900));
            have++;
        }
    }

    @Nullable
    static BodyEntity body(ServerLevel level, Mystery m) {
        if (m.body == null) return null;
        Entity e = level.getEntity(m.body);
        return e instanceof BodyEntity b && !b.isRemoved() ? b : null;
    }

    @Nullable
    static VillageFolkEntity healer(ServerLevel level, Villages.Village v, Mystery m) {
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (a instanceof VillageFolkEntity f && f.isAlive() && f.stationTask() == AssistantEntity.StationTask.HEAL && !m.culprits.contains(f.getUUID())) return f;
        }
        return m.investigator == null || m.investigatorPlayer ? null : Civics.find(level, m.investigator);
    }

    /** The coroner's word: the cause and the hour, from the body. */
    static void coroner(ServerLevel level, Mystery m, BodyEntity b, @Nullable Entity by) {
        if (m.coronerDone) return;
        m.coronerDone = true;
        long h = Math.floorMod(m.time, 24000L);
        String hour = h < 1000 ? "around dawn" : h < 6000 ? "in the morning" : h < 12000 ? "in the afternoon" : h < 13500 ? "around dusk"
            : h < 18000 ? "in the late evening" : "in the small hours";
        m.coroner = "Cause of death: " + m.cause + ". " + Bodies.wounds(m.cause) + " Dead since " + hour + " of day " + (m.time / 24000L) + ".";
        CompoundTag t = b.info().copy();
        t.putString("cause", m.cause);
        b.setInfo(t);
        Detective.note(m, by, (by instanceof VillageFolkEntity f && f.stationTask() == AssistantEntity.StationTask.HEAL ? "As coroner: " : "") + m.coroner, !(by instanceof net.minecraft.world.entity.player.Player));
        // The hour is itself a clue.
        for (Mystery.Clue c : m.clues) if ((c.kind.equals("hour") || c.kind.equals("wound")) && !c.found) Breadcrumbs.found(level, m, c, by);
        Detective.changed();
    }

    /** [suspects] A clue only a search of a player can turn up (the weapon, the goods, on it). */
    static boolean onPerson(Mystery.Clue c) {
        return c.at == null && c.holder == null && (c.kind.equals("weapon_person") || c.kind.equals("goods_person"));
    }

    // ------------------------------------------------------------------ the watch's own work

    static void watch(ServerLevel level, Villages.Village v, Mystery m) {
        if (m.investigator == null) return;
        VillageFolkEntity g = Civics.find(level, m.investigator);
        long game = level.getGameTime();
        if (game < m.watchNext) return;
        long step = Math.max(400, DetectiveConfig.watchDays() * 24000L / Math.max(4, m.clues.size() + 3));
        m.watchNext = game + pause(step);
        // A suspect a player named that the evidence doesn't hold: the watch lets it drop and works on.
        if (m.status == Mystery.Status.SUSPECT && m.accused != null && !m.guilty(m.accused) && WatchHouse.custodyOf(m.accused) == null) {
            Detective.note(m, g, "Nothing to hold " + m.accusedName + " on. Working on.", true);
            m.accused = null;
            m.accusedName = "";
            m.status = Mystery.Status.OPEN;
            return;
        }
        // The next clue not yet found: off to it.
        for (Mystery.Clue c : m.clues) {
            if (c.found || onPerson(c)) continue;                              // [suspects] what a player carries, only a search finds
            BlockPos to = c.at != null ? c.at : c.holder != null ? where(level, c.holder) : m.where;
            if (g != null && to != null && g.blockPosition().distSqr(to) > 25 && !hurry) {
                ERRANDS.put(g.getUUID(), new Errand(m.id, "clue:" + c.n, to, g.tickCount + 1200));
                return;
            }
            watchFinds(level, m, c, g);
            return;
        }
        // All found, or as many as there are: whom they leave, asked in turn.
        if (m.status == Mystery.Status.OPEN) question(level, m, g, game);
    }

    /** [crimefix] The watch has as many clues as there are to find; the most it questions, and how few a slip must leave to convict. */
    static final int QUESTION_MOST = 6;

    /** Whom the clues leave, asked in turn: the guilty slips and is named; an innocent's alibi holds. Out of leads, it goes cold. */
    static void question(ServerLevel level, Mystery m, @Nullable VillageFolkEntity g, long game) {
        List<Facts> left = m.left();
        if (left.size() <= QUESTION_MOST && !left.isEmpty()) {
            for (Facts s : left) {
                if (m.isPlayer(s.id())) {                                     // [suspects] a player: asked, searched, named only on what it gives away
                    if (PlayerSuspects.watchStep(level, m, g, s.id()) != 0) return;
                    continue;
                }
                if (m.guilty(s.id())) {
                    Detective.note(m, g, "Questioned " + s.name() + ": " + slipWords(m) + " Named as suspect.", true);
                    name(level, m, s.id(), s.name(), null);
                    m.slipped = true;                                         // [crimefix] the slip is evidence the court weighs
                    return;
                }
                if (m.asked.merge(s.id(), 1, Integer::sum) == 1) {
                    Detective.note(m, g, "Questioned " + s.name() + ". The alibi holds up.", true);
                    return;
                }
            }
        }
        if (m.watchStep++ > 3) {
            cold(level, m, "The watch has run out of leads.");
        } else {
            Detective.note(m, g, Lines.pick(new Random(game), Lines.WATCH_NOTHING), true);
        }
    }

    /** The watch's guard turns up a clue, and writes it up. */
    static void watchFinds(ServerLevel level, Mystery m, Mystery.Clue c, @Nullable VillageFolkEntity g) {
        if (c.found) return;
        if (c.kind.equals("witness") && c.holder != null) {
            Mystery.Sighting s = m.sighting(c.holder);
            if (s != null) s.told = true;
        }
        Breadcrumbs.found(level, m, c, g);
    }

    static String slipWords(Mystery m) {
        return "Couldn't keep their story straight; mentioned " + (m.secret.isEmpty() ? "things nobody had said" : m.secret) + " before anybody else had.";
    }

    @Nullable
    static BlockPos where(ServerLevel level, UUID who) {
        VillageFolkEntity f = Civics.find(level, who);
        return f == null ? null : f.blockPosition();
    }

    /** A suspect named (by the watch, or a player's accusation the evidence bears out). */
    static void name(ServerLevel level, Mystery m, UUID who, String name, @Nullable UUID by) {
        if (!who.equals(m.accused)) m.slipped = false;                       // [crimefix] a slip is the one named's
        m.accused = who;
        m.accusedName = name;
        m.accusedBy = by;
        if (m.slips.contains(who)) m.slipped = true;                         // [suspects] a player's own slip in questioning
        if (m.status == Mystery.Status.OPEN) m.status = Mystery.Status.SUSPECT;
        // [suspects] A player named on the case it is working: it can't run its own case; the watch takes it.
        if (m.investigatorPlayer && who.equals(m.investigator)) handBack(level, m, name + " is named in it themselves");
        Detective.changed();
        CrimeBoard.refresh(m.village);
    }

    /** The named suspect, if it is the culprit, taken in by the watch. (An innocent named is the accuser's affair: Accusations.) */
    static void arrestNamed(ServerLevel level, Villages.Village v, Mystery m) {
        if (m.accused == null) return;
        if (m.isPlayer(m.accused)) { PlayerSuspects.warrant(level, v, m); return; }   // [suspects] a player: the court's warrant (Justice)
        VillageFolkEntity f = Civics.find(level, m.accused);
        if (f == null || !f.isAlive()) return;
        if (WatchHouse.custodyOf(f.getUUID()) != null) {
            arrested(level, m, null);
            return;
        }
        if (!m.guilty(f.getUUID()) && !m.confessed) return;
        VillageFolkEntity g = Arrests.officerFor(level, v, f.blockPosition());
        if (g == null || g == f) return;
        if (WatchHouse.arrest(level, v, g, f, 0, "suspicion of " + m.kind.word, level.getDayTime() + 24000L * 2)) arrested(level, m, g);
    }

    static void arrested(ServerLevel level, Mystery m, @Nullable Entity by) {
        if (m.status == Mystery.Status.ARREST || m.status == Mystery.Status.COURT) return;
        m.status = Mystery.Status.ARREST;
        m.watchNext = level.getGameTime() + pause(2400);
        Detective.note(m, by, m.accusedName + " arrested on suspicion of " + m.kind.word + ".", by == null);
        Detective.changed();
    }

    /** A guard caught the culprit in the act's aftermath. */
    static void caught(ServerLevel level, Mystery m, VillageFolkEntity g, VillageFolkEntity culprit) {
        Villages.Village v = Villages.get(m.village);
        if (v == null) return;
        if (!m.reported) report(level, v, m, g.displayNameCap());
        m.investigator = g.getUUID();
        m.investigatorName = g.displayNameCap();
        for (Mystery.Clue c : m.clues) if (c.kind.equals("witness") && !c.found) Breadcrumbs.found(level, m, c, g);
        name(level, m, culprit.getUUID(), culprit.displayNameCap(), null);
        m.confessed = true;
        Detective.note(m, g, "Caught " + culprit.displayNameCap() + " running from " + m.place + ".", true);
        if (WatchHouse.arrest(level, v, g, culprit, 0, m.kind.word, level.getDayTime() + 24000L * 2)) arrested(level, m, g);
    }

    // ------------------------------------------------------------------ the court

    static void court(ServerLevel level, Villages.Village v, Mystery m, boolean presented) {
        long t = Math.floorMod(level.getDayTime(), 24000L);
        if (!presented && level.getGameTime() < m.watchNext) return;
        if (!presented && !hurry && (t < 1500 || t > 8000)) return;
        m.status = Mystery.Status.COURT;
        boolean guilty = convicts(m);
        VillageFolkEntity f = m.accused == null ? null : Civics.find(level, m.accused);
        if (guilty) {
            String sentence = sentence(level, v, m, f);
            m.verdict = "Guilty. " + sentence;
            m.status = Mystery.Status.SOLVED;
            Detective.note(m, null, "The court found " + m.accusedName + " guilty of " + m.kind.word + ". " + sentence, true);
            Villages.tell(v.id(), level.getDayTime() / 24000L, m.accusedName + " was found guilty of " + m.kind.word + " at " + m.place);
            // The accomplice goes down with it.
            for (int i = 1; i < m.culprits.size(); i++) Detective.note(m, null, m.culpritNames.get(i) + ", who was in it too, was fined and bound over.", true);
            mend(level, m);
            CrimeBoard.payBounty(level, m);
        } else {
            m.verdict = "Not guilty: the evidence wasn't there.";
            if (f != null) {
                CompoundTag c = WatchHouse.custodyOf(f.getUUID());
                if (c != null) { c.putLong("until", level.getDayTime()); Police.changed(); }
            }
            Detective.note(m, null, "The court let " + m.accusedName + " go: not enough evidence.", true);
            m.status = Mystery.Status.OPEN;
            m.accused = null;
            m.accusedName = "";
            m.slipped = false;
            // [crimefix] An acquittal counts towards going cold: the second and the watch gives it up, so no case loops.
            m.acquittals++;
            m.watchStep += 2;
            if (m.acquittals >= 2) {
                m.status = Mystery.Status.COLD;
                Detective.note(m, null, "Gone cold. " + Lines.pick(new Random(m.id), TWICE_LET_GO), true);
            }
        }
        if (!m.status.current()) close(level, m);
        Detective.changed();
    }

    /**
     * [crimefix] The court's test: the accused is the culprit, and it confessed, or the clues found weigh three (a strong
     * one three, any other one, the watch's slip of the tongue two), or it slipped and the found clues leave only a few,
     * itself among them.
     */
    static boolean convicts(Mystery m) {
        if (m.accused == null || !m.guilty(m.accused)) return false;
        if (m.confessed || m.weight() >= 3.0) return true;
        if (!m.slipped) return false;
        List<Facts> left = m.left();
        if (left.size() > QUESTION_MOST) return false;
        for (Facts f : left) if (f.id().equals(m.accused)) return true;
        return false;
    }

    static final String[] TWICE_LET_GO = {
        "The court has let a suspect go twice; the watch has nothing more to bring.",
        "Two acquittals. The watch won't put it to the council a third time on the same nothing.",
        "The council has sent it back twice. The watch files it.",
        "Twice before the court and twice let go. That's the end of it, for now.",
        "No third try: the court wants more than the watch has, and the watch has looked.",
        "Acquitted twice. The file goes in the drawer until something new turns up.",
    };

    /** By the crime: paying back and a fine, days in the cells, and for a killing, banishment. */
    static String sentence(ServerLevel level, Villages.Village v, Mystery m, @Nullable VillageFolkEntity f) {
        long now = level.getDayTime();
        int back = Math.max(m.coins, 0);
        if (f != null && back > 0 && m.victim != null) {
            int paid = Math.min(f.purse(), back);
            if (paid > 0 && f.spend(paid)) {
                VillageFolkEntity vic = Civics.find(level, m.victim);
                if (vic != null) vic.earn(paid);
            }
        }
        CompoundTag c = f == null ? null : WatchHouse.custodyOf(f.getUUID());
        switch (m.kind) {
            case MURDER -> {
                if (f != null) {
                    FolkCrimes.CompoundTagHolder.release(level, f);
                    FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "I'll go.", "You'll not see me again.", "I've nobody to blame but myself.",
                        "Keep your town, then.", "Don't follow me.", "It was never meant to go like this."));
                    f.walkOut();
                }
                return "Banished from " + Villages.name(v.id()) + ".";
            }
            case ASSAULT -> {
                if (c != null) { c.putLong("until", now + 24000L * 3); Police.changed(); }
                return "Three days in the cells, and the healer's bill.";
            }
            case BURGLARY -> {
                if (c != null) { c.putLong("until", now + 24000L * 2); Police.changed(); }
                return "Everything returned, and two days in the cells.";
            }
            default -> {
                if (c != null) { c.putLong("until", now + 6000L); Police.changed(); }
                return back > 0 ? back + " coins paid back, and a night in the cells." : "A fine and a night in the cells.";
            }
        }
    }

    /** What a vandal broke, put back. */
    static void mend(ServerLevel level, Mystery m) {
        if (m.brokeAt == null || m.broke.isEmpty()) return;
        try {
            BlockState st = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), TagParser.parseTag(m.broke));
            if (level.getBlockState(m.brokeAt).isAir()) level.setBlock(m.brokeAt, st, 3);
        } catch (Exception ignored) {
            // an unreadable state is left broken
        }
        m.broke = "";
    }

    static void cold(ServerLevel level, Mystery m, String why) {
        m.status = Mystery.Status.COLD;
        Detective.note(m, null, "Gone cold. " + why, true);
        close(level, m);
    }

    static void close(ServerLevel level, Mystery m) {
        PlayerSuspects.closed(level, m);                                // [suspects] what was held from a player, back to it (or forfeit)
        CrimeBoard.settle(level, m);                                    // [crimefix] a bounty nobody earned goes back to its posters
        m.closedAt = level.getDayTime();
        m.cleanAt = level.getDayTime() + (hurry ? 20 : 2000);
        m.cleanGame = level.getGameTime() + (hurry ? 20 : 2000);
        for (UUID u : new ArrayList<>(ERRANDS.keySet())) if (ERRANDS.get(u).caseId() == m.id) ERRANDS.remove(u);
        Detective.tell(m, "Closed: " + m.status.words + ".", null);
        CrimeBoard.refresh(m.village);
        Detective.changed();
    }

    /** The scene cleaned up: the tape and the markers down, the traces gone. */
    static void clean(ServerLevel level, Mystery m) {
        boolean mendedByBook = m.brokeAt != null && m.was.containsKey(m.brokeAt.asLong());
        gather(level, m);                                               // [crimefix] the clues on the ground, before they go
        Scene.clean(level, m);                                          // [crimescene] every cell put back as it was
        for (BlockPos p : m.tape) if (level.getBlockState(p).getBlock() instanceof CrimeTapeBlock) level.removeBlock(p, false);
        for (BlockPos p : m.markers) if (level.getBlockState(p).getBlock() instanceof EvidenceMarkerBlock) level.removeBlock(p, false);
        m.tape.clear();
        m.markers.clear();
        Breadcrumbs.clear(level, m, false);
        if (mendedByBook) m.broke = "";
        else mend(level, m);                                            // a case from before the book: the window put back all the same
        m.cleanAt = -1;
        Detective.changed();
    }

    static final String[] GATHERED = {
        "The watch bagged what was left at the scene before the tape came down: {what}.",
        "Taken up with the tape and filed on the board: {what}.",
        "Before the scene went back to the town, the watch collected {what}.",
        "The watch went over the scene one last time and filed {what}.",
        "Picked up at the scene as it was cleared: {what}. On the board now.",
        "Nothing left lying: the watch took {what} when it cleared the scene.",
    };

    /**
     * [crimefix] The scene taken up: a clue still lying in the world, unfound, is not lost. On an open case the watch
     * finds it as the tape comes down and files it on the board; on a closed one it is set aside, found if it is reopened.
     */
    static void gather(ServerLevel level, Mystery m) {
        java.util.Set<Integer> lying = new java.util.TreeSet<>();
        for (Map.Entry<Long, Integer> e : m.traces.entrySet()) {
            if (e.getValue() <= 0) continue;
            if (!(level.getBlockState(BlockPos.of(e.getKey())).getBlock() instanceof ClueBlock)) continue;
            Mystery.Clue c = m.clue(e.getValue());
            if (c != null && !c.found) lying.add(c.n);
        }
        if (lying.isEmpty()) return;
        if (!m.status.current()) {
            m.lost.addAll(lying);
            Detective.changed();
            return;
        }
        fileAsWatch(level, m, lying, GATHERED);
    }

    /** These clues found by the watch, bagged and filed, in one note. */
    static void fileAsWatch(ServerLevel level, Mystery m, java.util.Collection<Integer> which, String[] lines) {
        List<String> what = new ArrayList<>();
        String when = Detective.when(level.getDayTime());
        for (int n : which) {
            Mystery.Clue c = m.clue(n);
            if (c == null || c.found) continue;
            c.found = true;
            c.foundAt = level.getDayTime();
            c.foundBy = "the watch";
            if (!c.evidence.isEmpty()) m.evidence.add(c.evidence + "|" + c.text + "|at the scene|the watch|" + when);
            what.add(c.text.isEmpty() ? "a trace" : Character.toLowerCase(c.text.charAt(0)) + c.text.substring(1));
        }
        if (what.isEmpty()) return;
        Detective.note(m, null, Lines.fill(Lines.pick(new Random(m.id + level.getGameTime()), lines), "what", String.join("; ", what)), true);
        Detective.changed();
    }

    static final String[] REOPENED_FILED = {
        "The watch's notes from the scene go back on the board: {what}.",
        "From the file kept when the tape came down: {what}.",
        "Out of the watch's drawer, with the case: {what}.",
        "What the watch took up at the scene, filed again: {what}.",
        "The old scene notes come back with it: {what}.",
        "Pinned up again from the watch's records: {what}.",
    };

    /** [crimefix] A cold case reopened: what was taken up with its scene is filed again, found by the watch. */
    static void reopened(ServerLevel level, Mystery m) {
        if (m.lost.isEmpty()) return;
        List<Integer> was = new ArrayList<>(m.lost);
        m.lost.clear();
        fileAsWatch(level, m, was, REOPENED_FILED);
    }

    /** The rain takes the boot prints (all of them: the tests' old way; the round thins them with Scene.weather). */
    static void washPrints(ServerLevel level, Mystery m) {
        boolean any = false;
        for (Long l : m.traces.keySet()) if (level.getBlockState(BlockPos.of(l)).getBlock() instanceof ClueBlock
            && level.getBlockState(BlockPos.of(l)).getValue(ClueBlock.TRACE) == ClueBlock.Trace.FOOTPRINT && level.canSeeSky(BlockPos.of(l))) { any = true; break; }
        if (!any) return;
        Breadcrumbs.clear(level, m, true);
        boolean lost = false;
        for (Mystery.Clue c : m.clues) if ((c.kind.equals("footprints") || c.kind.equals("trail")) && !c.found) lost = true;
        if (lost) Detective.note(m, null, "The rain has washed the boot prints away.", true);
    }

    // ------------------------------------------------------------------ the folk's part (Detective's hold)

    @Nullable
    static String hold(VillageFolkEntity f, ServerLevel level) {
        Errand e = ERRANDS.get(f.getUUID());
        if (e == null) return null;
        Mystery m = Detective.get(e.caseId());
        if (m == null || !m.status.current() || f.tickCount > e.until()) {
            ERRANDS.remove(f.getUUID());
            return null;
        }
        boolean there = f.blockPosition().distSqr(e.to()) <= (e.kind().equals("look") ? 2 : 6)
            // [crimescene] a taped scene is worked from close by when the way in is barred (the tape, a wall): near enough, and stuck
            || !e.kind().equals("look") && m.taped && f.blockPosition().distSqr(e.to()) <= 30 && f.getNavigation().isDone();
        if (!there) {
            walk(f, e.to(), e.kind().equals("look") ? 0.6 : 0.8);
            return e.kind().equals("look") ? "going to see what's happened" : e.kind().equals("coroner") ? "going to examine a body" : "on a case";
        }
        f.getNavigation().stop();
        f.getLookControl().setLookAt(m.where.getX() + 0.5, m.where.getY() + 0.5, m.where.getZ() + 0.5);
        switch (e.kind()) {
            case "look" -> {
                if (f.getRandom().nextInt(400) == 0) FolkTalk.speak(f, Scene.onlooker(m, f, new Random()));
                return "watching from the tape";
            }
            case "coroner" -> {
                BodyEntity b = body(level, m);
                if (b != null) {
                    FolkAction.play(f, FolkAction.Act.KNEEL, 60);
                    coroner(level, m, b, f);
                }
                ERRANDS.remove(f.getUUID());
                return "examining a body";
            }
            default -> {
                if (e.kind().startsWith("clue:")) {
                    Mystery.Clue c = m.clue(Integer.parseInt(e.kind().substring(5)));
                    if (c != null) watchFinds(level, m, c, f);
                }
                ERRANDS.remove(f.getUUID());
                return "on a case";
            }
        }
    }

    private static void walk(VillageFolkEntity f, BlockPos to, double speed) {
        Integer last = PATHED.get(f.getUUID());
        if (last == null || f.tickCount - last > 40 || f.tickCount < last || f.getNavigation().isDone()) {
            f.walkTo(to, speed);
            PATHED.put(f.getUUID(), f.tickCount);
        }
    }

    /** The crier's lines: the latest crime, and the latest verdict. */
    static List<String> crier(UUID village, long day) {
        List<String> out = new ArrayList<>();
        for (Mystery m : Detective.current(village)) {
            if (!m.reported) continue;
            out.add(Lines.fill(Lines.pick(new Random(m.id + day), Lines.CRIER), "what", m.kind.headline, "place", m.place));
            break;
        }
        for (Mystery m : Detective.cases(village)) {
            if (m.status == Mystery.Status.SOLVED && m.closedAt / 24000L == day) {
                out.add("By the court's judgement: " + m.accusedName + ", guilty of " + m.kind.word + ".");
                break;
            }
        }
        return out;
    }

    static String cap(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
