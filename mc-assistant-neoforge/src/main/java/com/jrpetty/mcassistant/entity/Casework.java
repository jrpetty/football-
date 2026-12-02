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
            for (Mystery.Clue c : m.clues) if (c.kind.equals("hour") && !c.found) Breadcrumbs.found(level, m, c, null);
        }
        Villages.tell(v.id(), level.getDayTime() / 24000L, m.title() + ": " + m.what());
        Detective.changed();
    }

    /** By town: the day the watch last looked for a board to hang. */
    private static final Map<UUID, Long> BOARD_LOOKED = new ConcurrentHashMap<>();

    /**
     * The watch hangs a Crime Board in its watch house if there's none: on an inside wall at head height, nothing in front
     * of it, out of the stores' planks and paper. Once a day a town at most.
     */
    static void hangBoard(ServerLevel level, Villages.Village v) {
        long day = level.getDayTime() / 24000L;
        Long last = BOARD_LOOKED.get(v.id());
        if (last != null && last == day) return;
        BOARD_LOOKED.put(v.id(), day);
        BlockPos wh = Villages.builtAt(v.id(), WatchHouse.STRUCTURE);
        if (wh == null || !level.isLoaded(wh)) return;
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
        net.minecraft.world.item.ItemStack planks = Crafts.takeOne(level, v, s -> s.is(net.minecraft.tags.ItemTags.PLANKS));
        if (planks.isEmpty()) return;
        net.minecraft.world.item.ItemStack paper = Crafts.takeOne(level, v, s -> s.is(net.minecraft.world.item.Items.PAPER));
        if (paper.isEmpty()) {
            Crafts.store(level, v, planks);
            return;
        }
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
        for (Mystery.Clue c : m.clues) if (c.kind.equals("hour") && !c.found) Breadcrumbs.found(level, m, c, by);
        Detective.changed();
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
            if (c.found) continue;
            BlockPos to = c.at != null ? c.at : c.holder != null ? where(level, c.holder) : m.where;
            if (g != null && to != null && g.blockPosition().distSqr(to) > 25 && !hurry) {
                ERRANDS.put(g.getUUID(), new Errand(m.id, "clue:" + c.n, to, g.tickCount + 1200));
                return;
            }
            watchFinds(level, m, c, g);
            return;
        }
        // All found, or as many as there are: whom they leave, asked in turn.
        if (m.status == Mystery.Status.OPEN) {
            List<Facts> left = m.left();
            if (left.size() <= 6 && !left.isEmpty()) {
                for (Facts s : left) {
                    if (m.guilty(s.id())) {
                        Detective.note(m, g, "Questioned " + s.name() + ": " + slipWords(m) + " Named as suspect.", true);
                        name(level, m, s.id(), s.name(), null);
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
        m.accused = who;
        m.accusedName = name;
        m.accusedBy = by;
        if (m.status == Mystery.Status.OPEN) m.status = Mystery.Status.SUSPECT;
        Detective.changed();
        CrimeBoard.refresh(m.village);
    }

    /** The named suspect, if it is the culprit, taken in by the watch. (An innocent named is the accuser's affair: Accusations.) */
    static void arrestNamed(ServerLevel level, Villages.Village v, Mystery m) {
        if (m.accused == null) return;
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
        boolean guilty = m.accused != null && (m.confessed || m.weight() >= 3.0) && m.guilty(m.accused);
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
        }
        if (!m.status.current()) close(level, m);
        Detective.changed();
    }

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
