package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.DetectiveConfig;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.detective.EvidencePlan;
import com.jrpetty.mcassistant.detective.Facts;
import com.jrpetty.mcassistant.detective.Lead;
import com.jrpetty.mcassistant.detective.Lines;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Bodies;
import com.jrpetty.mcassistant.entity.BodyEntity;
import com.jrpetty.mcassistant.entity.CrimeBoard;
import com.jrpetty.mcassistant.entity.Detective;
import com.jrpetty.mcassistant.entity.Mystery;
import com.jrpetty.mcassistant.entity.PlayerLife;
import com.jrpetty.mcassistant.entity.Social;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.item.EvidenceBagItem;
import com.jrpetty.mcassistant.entity.LifePage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * [detective] The crime and detective game (entity/Detective and its parts): a crime leaves a chain of clues that
 * narrows to the culprit; a witness describes the culprit as it really was and never wrongly; the guilty give themselves
 * away on a light question and confess when pressed; an innocent accused is hurt and thinks less of you; the board lists
 * the case and keeps a player's note and the watch's; a body is laid, examined and buried; the watch solves a case
 * nobody works; the evidence profiles come out as configured, a subtle case still narrows to five or fewer and a
 * single-clue case is still solvable; a witness to an assault runs from it, walking every step; a constable's search
 * bags what's hidden and a non-constable is politely refused.
 *
 * <p>Each test has its own batch and its own ground: x 14000000 to 14240000, z 70000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class DetectiveGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 70000;

    // ------------------------------------------------------------------ helpers

    private static BlockPos flat(ServerLevel level, int cx, int cz, int r) {
        int y = Kit.surface(level, cx, cz).getY();
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                for (int dy = -3; dy < 0; dy++) {
                    level.setBlock(new BlockPos(x, y + dy, z), dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2 | 16);
                }
                for (int dy = 0; dy < 12; dy++) {
                    BlockPos p = new BlockPos(x, y + dy, z);
                    if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
        }
        return new BlockPos(cx, y, cz);
    }

    private static void at(ServerLevel level, long hour) {
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + hour);
        level.updateSkyBrightness();
        level.setWeatherParameters(6000, 0, false, false);
    }

    /** A town of folk standing in a ring round the heart (still, unless told otherwise). */
    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, BlockPos heart, int n) {
        List<VillageFolkEntity> out = new ArrayList<>();
        StationTask[] trades = { StationTask.FARM, StationTask.SMITH, StationTask.MINE, StationTask.COOK, StationTask.FISH, StationTask.WOOD,
            StationTask.TAILOR, StationTask.FARM, StationTask.SHOP, StationTask.BREW };
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            BlockPos p = heart.offset((int) Math.round(Math.cos(a) * 9), 0, (int) Math.round(Math.sin(a) * 9));
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, p, 0.0F);
            helper.assertTrue(f != null, "raised folk " + i);
            f.setJob(trades[i % trades.length]);
            out.add(f);
        }
        return out;
    }

    private static void still(VillageFolkEntity f, Direction looks) {
        f.setNoAi(true);
        f.setYRot(looks.toYRot());
        f.setYHeadRot(looks.toYRot());
        f.setYBodyRot(looks.toYRot());
    }

    private static void place(VillageFolkEntity f, BlockPos p) {
        f.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, f.getYRot(), 0.0F);
        f.getNavigation().stop();
    }

    private static void face(VillageFolkEntity f, VillageFolkEntity at) {
        double dx = at.getX() - f.getX(), dz = at.getZ() - f.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        f.setYRot(yaw);
        f.setYHeadRot(yaw);
        f.setYBodyRot(yaw);
        f.setXRot(0);
    }

    private static void start(ServerLevel level, int x, int r) {
        Kit.reset(level);
        Kit.hold(level, x, Z, r);
        Kit.prepare(level, x, Z, r);
        Detective.standDownForTests(true);
    }

    private static void log(String prefix, Mystery m) {
        Kit.log(prefix + " case " + m.id + " " + m.title() + ": " + m.what() + "; profile " + m.profile() + "; status " + m.status() + "; culprit "
            + m.culpritName() + "; strength " + m.strength() + "; left by all " + m.leftByAll().size() + " of " + m.suspects().size());
        for (Mystery.Clue c : m.clues()) Kit.log(prefix + "   clue " + c.n + " " + c.kind + (c.strong ? " (strong)" : "") + (c.found() ? " found by " + c.foundBy() : "")
            + ": " + c.text + " -> " + c.hint);
        for (Mystery.Sighting s : m.sightings()) Kit.log(prefix + "   saw: " + s.name + " " + s.recall.tags());
        for (Mystery.Note n : m.notes()) Kit.log(prefix + "   note " + n.name + (n.auto ? " (auto)" : "") + ": " + n.text);
    }

    /** Does what was said contain one of these lines (its words between the placeholders, all of them)? */
    private static boolean containsAny(String said, String[] lines) {
        for (String l : lines) {
            boolean all = true, any = false;
            for (String part : l.split("\\{[a-z]+\\}")) {
                String k = part.trim();
                if (k.length() < 4) continue;
                any = true;
                if (!said.contains(k)) { all = false; break; }
            }
            if (any && all) return true;
        }
        return false;
    }

    // ============================================================ dt01: every crime leaves a solvable chain

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt01_chain")
    public static void dt01_chain(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14000000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 9);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        // A stall's crate of goods by the heart, for the shoplifter.
        BlockPos stall = heart.offset(2, 0, 2);
        level.setBlock(stall, Blocks.CHEST.defaultBlockState(), 3);
        if (level.getBlockEntity(stall) instanceof Container c) c.setItem(0, new ItemStack(Items.BREAD, 16));
        folk.get(0).earn(20);
        folk.get(4).earn(20);
        Mystery.Kind[] kinds = { Mystery.Kind.PICKPOCKET, Mystery.Kind.SHOPLIFTING, Mystery.Kind.FRAUD, Mystery.Kind.ASSAULT };
        helper.runAtTickTime(20, () -> {
            for (int i = 0; i < kinds.length; i++) {
                VillageFolkEntity culprit = folk.get(i + 1), victim = folk.get(i == 2 ? 4 : 0);
                Mystery m = Detective.commitForTests(level, culprit, kinds[i], kinds[i] == Mystery.Kind.SHOPLIFTING ? null : victim,
                    kinds[i] == Mystery.Kind.SHOPLIFTING ? stall : null);
                helper.assertTrue(m != null, kinds[i] + " was done");
                log("dt01", m);
                Facts now = Detective.factsForTests(culprit);
                helper.assertTrue(m.truth().id().equals(culprit.getUUID()) && m.truth().male() == now.male() && m.truth().height() == now.height()
                    && m.truth().trade().equals(now.trade()), "the books' culprit is the folk as it was");
                helper.assertTrue(!m.clues().isEmpty(), kinds[i] + ": it left something: " + m.clues().size());
                for (Mystery.Clue c : m.clues()) {
                    helper.assertTrue(Lead.allAdmit(c.leads, m.truth()), kinds[i] + ": clue " + c.kind + " never points away from the culprit");
                }
                List<Facts> left = m.leftByAll();
                helper.assertTrue(left.stream().anyMatch(f -> f.id().equals(culprit.getUUID())), kinds[i] + ": the culprit is among those the clues leave");
                helper.assertTrue(left.size() <= 6, kinds[i] + ": a short list: " + left.size());
                for (int k = 0; k + 1 < m.clues().size(); k++) {
                    helper.assertTrue(!m.clues().get(k).hint.isEmpty(), kinds[i] + ": each clue points on to the next: clue " + (k + 1));
                }
            }
            helper.succeed();
        });
    }

    // ============================================================ dt02: a witness, accurate

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt02_witness")
    public static void dt02_witness(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14020000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), near = folk.get(2), far = folk.get(3);
        victim.earn(15);
        place(victim, heart);
        place(culprit, heart.offset(1, 0, 0));
        place(near, heart.offset(7, 0, 0));
        place(far, heart.offset(0, 0, 15));
        face(near, culprit);
        face(far, culprit);
        helper.runAtTickTime(20, () -> {
            Mystery day = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            log("dt02 day", day);
            Mystery.Sighting s = null;
            for (Mystery.Sighting o : day.sightings()) if (o.who.equals(near.getUUID())) s = o;
            helper.assertTrue(s != null, "the folk looking on from seven blocks saw it");
            helper.assertTrue(s.recall.consistentWith(day.truth()), "what it saw is true of the culprit: " + s.recall.tags());
            helper.assertTrue(s.recall.male == (day.truth().male() ? 1 : 0), "it got the culprit's sex right, close up by day");
            helper.assertTrue(s.recall.outfitSeen && s.recall.trade.equals(day.truth().trade()), "and its clothes: " + s.recall.outfit);
            String said = s.recall.describe(new Random(1));
            Kit.log("dt02 the witness: " + said);
            // By night, from further off: vaguer, never wrong.
            level.setDayTime((level.getDayTime() / 24000L) * 24000L + 18000L);
            level.updateSkyBrightness();
            VillageFolkEntity c2 = folk.get(4);
            place(c2, heart.offset(0, 0, 2));
            face(far, c2);
            Mystery night = Detective.commitForTests(level, c2, Mystery.Kind.ASSAULT, victim, null);
            log("dt02 night", night);
            for (Mystery.Sighting o : night.sightings()) {
                helper.assertTrue(o.recall.consistentWith(night.truth()), "by night, still never wrong: " + o.name + " " + o.recall.tags());
                if (o.who.equals(far.getUUID())) {
                    helper.assertTrue(o.recall.colour == -1, "no colours seen by night from afar");
                    helper.assertTrue(o.recall.detail() <= s.recall.detail() + 1, "and vaguer than close by day");
                }
            }
            helper.succeed();
        });
    }

    // ============================================================ dt03: the guilty give themselves away

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt03_tell")
    public static void dt03_tell(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14040000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), innocent = folk.get(2);
        victim.earn(15);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(culprit.getX() + 1.5, culprit.getY(), culprit.getZ());
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            String guilty = Detective.askForTests(culprit, p, "Where were you when it happened?");
            Kit.log("dt03 the culprit: " + guilty);
            helper.assertTrue(guilty != null && (containsAny(guilty, Lines.QUICK) || containsAny(guilty, Lines.FALSE_FRIEND)),
                "the alibi too quick and too neat, or a friend's name that won't bear it out: " + guilty);
            helper.assertTrue(containsAny(guilty, Lines.EYES) || containsAny(guilty, Lines.SWEAT) || containsAny(guilty, Lines.GLANCE),
                "and something to see: " + guilty);
            String knows = Detective.askForTests(culprit, p, "Know anything about the trouble?");
            Kit.log("dt03 the culprit, on the case: " + knows);
            helper.assertTrue(knows.contains(m.secret()) || containsAny(knows, Lines.DODGE), "a slip: what only the culprit knows (" + m.secret() + "): " + knows);
            String clean = Detective.askForTests(innocent, p, "Where were you when it happened?");
            Kit.log("dt03 an innocent: " + clean);
            helper.assertTrue(!containsAny(clean, Lines.QUICK) && !containsAny(clean, Lines.SWEAT) && !containsAny(clean, Lines.EYES),
                "the innocent shows no tell: " + clean);
            String one = Detective.askForTests(culprit, p, "Come on. The truth, now.");
            String two = Detective.askForTests(culprit, p, "Come on. The truth, now.");
            Kit.log("dt03 pressed: " + one + " / " + two);
            helper.assertTrue(m.confessed() && culprit.getUUID().equals(m.accused()), "pressed, it confessed: " + two);
            log("dt03", m);
            helper.succeed();
        });
    }

    // ============================================================ dt04: an innocent accused

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt04_wronged")
    public static void dt04_wronged(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14060000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), innocent = folk.get(3);
        victim.earn(15);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(innocent.getX() + 1.5, innocent.getY(), innocent.getZ());
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            innocent.persona().feelFor(p.getUUID(), p.getName().getString(), 30);
            int before = innocent.persona().affinity(p.getUUID());
            String said = Detective.accuseForTests(level, innocent, p, m);
            int after = innocent.persona().affinity(p.getUUID());
            Kit.log("dt04 accused: " + said + " (" + before + " -> " + after + ")");
            helper.assertTrue(containsAny(said, Lines.UPSET) || containsAny(said, Lines.HURT), "hurt or angry: " + said);
            helper.assertTrue(after <= before - 10, "it thinks a good deal less of the accuser: " + before + " -> " + after);
            helper.assertTrue(Detective.playerForTests(p.getUUID()).getCompound("wronged").contains(innocent.getStringUUID()), "the wrong is remembered");
            helper.assertTrue(m.status() == Mystery.Status.OPEN && m.accused() == null, "the case stays open, nobody accused");
            String sorry = Detective.askForTests(innocent, p, "I'm sorry I accused you.");
            int mended = innocent.persona().affinity(p.getUUID());
            Kit.log("dt04 sorry: " + sorry + " (" + after + " -> " + mended + ")");
            helper.assertTrue(mended > after, "an apology mends some of it");
            helper.succeed();
        });
    }

    // ============================================================ dt05: the board, its notes

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt05_board")
    public static void dt05_board(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14080000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), guard = folk.get(5);
        guard.setJob(StationTask.GUARD);
        victim.earn(15);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(heart.getX() + 0.5, heart.getY(), heart.getZ() + 0.5);
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            CompoundTag a = new CompoundTag();
            a.putInt("case", m.id);
            a.putString("text", "The prints by the well look fresh. Somebody small?");
            CrimeBoard.actForTests(p, "note", a);
            Detective.noteForTests(m, guard, "Found muddy boot prints leading east", true);
            Villages.Village v = Villages.get(victim.ownerId());
            CompoundTag board = CrimeBoard.buildForTests(p, v);
            CompoundTag card = null;
            for (Tag t : board.getList("cases", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getInt("id") == m.id) card = (CompoundTag) t;
            helper.assertTrue(card != null, "the board lists the case");
            helper.assertTrue(card.getBoolean("current") && card.getString("status").equals("OPEN") && !card.getString("strength").isEmpty(),
                "open, with its lead strength: " + card.getString("strength"));
            boolean mine = false, watch = false;
            for (Tag t : card.getList("notes", Tag.TAG_COMPOUND)) {
                CompoundTag n = (CompoundTag) t;
                if (n.getBoolean("player") && n.getString("text").contains("prints by the well") && n.hasUUID("u") && n.getUUID("u").equals(p.getUUID())) mine = true;
                if (n.getBoolean("auto") && n.getString("name").equals(guard.displayNameCap()) && n.getString("text").contains("boot prints leading east")
                    && n.getLong("look") == guard.clientLook()) watch = true;
            }
            helper.assertTrue(mine, "the player's note, with the player's face and name");
            helper.assertTrue(watch, "the watch's note, with the guard's face and name");
            helper.assertTrue(card.getList("suspects", Tag.TAG_COMPOUND).size() >= 4, "the suspects, with their faces: " + card.getList("suspects", Tag.TAG_COMPOUND).size());
            // Followed: it is the player's to follow and to take on.
            CrimeBoard.actForTests(p, "take", a);
            helper.assertTrue(p.getUUID().equals(m.investigator()), "taken on by the player");
            helper.assertTrue(Detective.caseForTests(m.id) != null, "kept with the world");
            helper.succeed();
        });
    }

    // ============================================================ dt06: a body

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt06_body")
    public static void dt06_body(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14100000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 4);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity dead = folk.get(2);
        String name = dead.displayNameCap();
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(dead.getX() + 1, dead.getY(), dead.getZ());
        BodyEntity[] held = new BodyEntity[1];
        helper.runAtTickTime(10, () -> dead.hurt(level.damageSources().generic(), 1000.0F));
        helper.runAtTickTime(40, () -> {
            List<BodyEntity> bodies = Bodies.near(level, dead.blockPosition(), 4);
            helper.assertTrue(!bodies.isEmpty(), "a body lies where " + name + " fell");
            BodyEntity b = bodies.get(0);
            helper.assertTrue(b.deadName().equals(name), "it is " + name + ": " + b.deadName());
            helper.assertTrue(!b.cause().isEmpty(), "with a cause: " + b.cause());
            helper.assertTrue(Math.abs(b.getY() - heart.getY()) < 1.0, "on the ground, not floating or sunk: " + b.getY() + " vs " + heart.getY());
            PlayerLife.open(p, "body", LifePage.args("id", b.getId()));
            String page = PlayerLife.pageForTests(p).toString();
            helper.assertTrue(page.contains(name) && page.contains("Cause of death"), "examined: its name and the cause");
            Bodies.bury(b, "buried");
            helper.assertTrue(b.isRemoved(), "buried");
            // The API, and the while an unattended body waits.
            VillageFolkEntity other = folk.get(3);
            BodyEntity api = Bodies.spawnForTests(level, other, "an arrow in the chest");
            helper.assertTrue(api != null && api.cause().equals("an arrow in the chest"), "the API lays a body with its cause");
            held[0] = api;
        });
        helper.runAtTickTime(80, () -> {
            DetectiveConfig.bodyMinutesForTests = 0.001;
            Bodies.tickForTests(level, held[0]);
            DetectiveConfig.bodyMinutesForTests = null;
            helper.assertTrue(held[0].isRemoved(), "unattended past the config's while, it is taken away");
            helper.succeed();
        });
    }

    // ============================================================ dt07: the watch solves a case nobody works

    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "dt07_watch")
    public static void dt07_watch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14120000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 7);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), guard = folk.get(6);
        guard.setJob(StationTask.GUARD);
        guard.setNoAi(false);
        victim.earn(15);
        Detective.hurryForTests(true);
        int[] id = { -1 };
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            id[0] = m.id;
        });
        helper.onEachTick(() -> {
            if (id[0] < 0) return;
            Mystery m = Detective.caseForTests(id[0]);
            long t = helper.getTick();
            if (t % 200 == 0) Kit.log("dt07 tick " + t + ": " + m.status() + ", investigator " + m.investigatorName() + ", found " + m.found().size()
                + " of " + m.clues().size() + ", accused " + m.accused());
            if (m.accused() != null) {
                log("dt07", m);
                helper.assertTrue(culprit.getUUID().equals(m.accused()), "the watch named the culprit");
                helper.assertTrue(guard.getUUID().equals(m.investigator()), "the guard took the case");
                helper.assertTrue(m.notes().stream().anyMatch(n -> n.auto && n.name.equals(guard.displayNameCap()) && n.text.startsWith("Questioned")),
                    "and wrote up its questioning, in its own name");
                helper.succeed();
                return;
            }
            if (m.status() == Mystery.Status.COLD) { log("dt07", m); helper.fail("the case went cold"); }
            if (t > 2900) { log("dt07", m); helper.fail("still " + m.status() + " after " + t / 20 + " s"); }
        });
    }

    // ============================================================ dt08: the evidence mix

    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "dt08_profiles")
    public static void dt08_profiles(GameTestHelper helper) {
        int[] w = DetectiveConfig.weights();
        EvidencePlan.Weights weights = new EvidencePlan.Weights(w[0], w[1], w[2], w[3]);
        Random r = new Random(8);
        int[] n = new int[4];
        int total = 20000;
        for (int i = 0; i < total; i++) n[EvidencePlan.roll(r, weights, EvidencePlan.Mods.NEUTRAL).ordinal()]++;
        double sum = w[0] + w[1] + w[2] + w[3];
        for (int i = 0; i < 4; i++) {
            double got = n[i] / (double) total, want = w[i] / sum;
            Kit.log("dt08 " + EvidencePlan.Profile.values()[i] + ": " + String.format("%.3f", got) + " (configured " + String.format("%.3f", want) + ")");
            helper.assertTrue(Math.abs(got - want) < 0.03, EvidencePlan.Profile.values()[i] + " " + got + " vs " + want);
        }
        helper.succeed();
    }

    // ============================================================ dt09: a subtle case still narrows

    /**
     * A subtle case, asked for, with its luck fixed: a town of fourteen, half of them farmers and the rest in a few shared
     * trades, so no one trade's clothes single anybody out. Whatever the planner can make of it, the clues cross at five or
     * fewer with the culprit among them, and none of them names the culprit outright.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt09_subtle")
    public static void dt09_subtle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14160000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 16000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 14);
        StationTask[] shared = { StationTask.FARM, StationTask.FARM, StationTask.MINE, StationTask.FARM, StationTask.WOOD, StationTask.MINE, StationTask.FARM };
        for (int i = 0; i < folk.size(); i++) {
            VillageFolkEntity f = folk.get(i);
            still(f, Direction.NORTH);
            f.setJob(shared[i % shared.length]);
            f.setHome(heart.offset(i * 2 - 14, 0, 14));
        }
        folk.get(0).earn(60);
        helper.runAtTickTime(20, () -> {
            Detective.profileForTests(EvidencePlan.Profile.SUBTLE);
            Detective.seedForTests(9L);
            int subtle = 0;
            try {
                for (int i = 1; i < 6; i++) {
                    place(folk.get(i), heart.offset(0, 0, -28));                 // out of everybody's sight: no witness to name it
                    Mystery m = Detective.commitForTests(level, folk.get(i), Mystery.Kind.PICKPOCKET, folk.get(0), null);
                    log("dt09", m);
                    List<Facts> left = m.leftByAll();
                    helper.assertTrue(left.stream().anyMatch(f -> f.id().equals(m.culprit())), "the culprit is among those the clues leave");
                    helper.assertTrue(left.size() <= 5, "asked for subtle, it narrows to five or fewer: " + left.size());
                    for (Mystery.Clue c : m.clues()) helper.assertTrue(!c.strong, "nothing in it names the culprit outright: " + c.kind);
                    if (m.profile() == EvidencePlan.Profile.SUBTLE) subtle++;
                }
            } finally {
                Detective.profileForTests(null);
                Detective.seedForTests(null);
            }
            Kit.log("dt09 " + subtle + " of 5 came out subtle (the rest fell back to fewer, still faint, clues)");
            helper.succeed();
        });
    }

    // ============================================================ dt10: a single clue is still solvable

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt10_single")
    public static void dt10_single(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14180000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 8);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        for (int i = 0; i < folk.size(); i++) folk.get(i).setHome(heart.offset(i * 3 - 12, 0, 14));
        folk.get(0).earn(40);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        helper.runAtTickTime(20, () -> {
            Detective.profileForTests(EvidencePlan.Profile.SINGLE);
            Mystery m = Detective.commitForTests(level, folk.get(2), Mystery.Kind.PICKPOCKET, folk.get(0), null);
            Detective.profileForTests(null);
            Detective.reportForTests(level, m);
            log("dt10", m);
            java.util.Set<String> kinds = new java.util.HashSet<>();
            for (Mystery.Clue c : m.clues()) kinds.add(c.kind);
            if (m.profile() == EvidencePlan.Profile.SINGLE) helper.assertTrue(kinds.size() == 1, "one kind of evidence only: " + kinds);
            List<Facts> left = m.leftByAll();
            helper.assertTrue(left.stream().anyMatch(f -> f.id().equals(m.culprit())) && left.size() <= 6, "a shortlist with the culprit on it: " + left.size());
            // And the shortlist questioned lightly: only the culprit shows a tell.
            int tells = 0;
            for (Facts s : left) {
                VillageFolkEntity f = null;
                for (VillageFolkEntity o : folk) if (o.getUUID().equals(s.id())) f = o;
                if (f == null) continue;
                p.moveTo(f.getX() + 1.5, f.getY(), f.getZ());
                String said = Detective.askForTests(f, p, "Where were you when it happened?");
                boolean tell = containsAny(said, Lines.QUICK) || containsAny(said, Lines.FALSE_FRIEND);
                Kit.log("dt10 asked " + s.name() + (m.guilty(s.id()) ? " (guilty)" : "") + ": " + said);
                if (tell) tells++;
                helper.assertTrue(tell == m.guilty(s.id()), "a tell from the culprit and only the culprit: " + s.name());
            }
            helper.assertTrue(tells == 1, "exactly one gave itself away");
            helper.succeed();
        });
    }

    // ============================================================ dt11: a witness runs from an assault, walking every step

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "dt11_panic")
    public static void dt11_panic(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14200000;
        start(level, x, 48);
        BlockPos heart = flat(level, x, Z, 40);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 5);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), seer = folk.get(2);
        for (VillageFolkEntity f : folk) if (f != seer) still(f, Direction.NORTH);
        place(victim, heart);
        place(culprit, heart.offset(1, 0, 0));
        place(seer, heart.offset(6, 0, 0));
        seer.life().setTraitsForTests(Social.Trait.SHY, Social.Trait.CURIOUS);
        double[] start = new double[1];
        double[] most = new double[1];
        double[] last = new double[3];
        int[] id = { -1 };
        helper.runAtTickTime(20, () -> {
            seer.getNavigation().stop();
            face(seer, culprit);
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.ASSAULT, victim, null);
            id[0] = m.id;
            start[0] = Math.sqrt(seer.distanceToSqr(heart.getX() + 0.5, heart.getY(), heart.getZ() + 0.5));
            last[0] = seer.getX(); last[1] = seer.getY(); last[2] = seer.getZ();
            Kit.log("dt11 the witness reacts: " + Detective.panicForTests(seer) + " at " + String.format("%.1f", start[0]) + " from the scene; saw: "
                + m.sightings().stream().map(s -> s.name).toList());
        });
        helper.onEachTick(() -> {
            if (id[0] < 0) return;
            double dx = seer.getX() - last[0], dy = seer.getY() - last[1], dz = seer.getZ() - last[2];
            double step = Math.sqrt(dx * dx + dy * dy + dz * dz);
            most[0] = Math.max(most[0], step);
            last[0] = seer.getX(); last[1] = seer.getY(); last[2] = seer.getZ();
            helper.assertTrue(step < 1.5, "a step, not a jump: " + String.format("%.2f", step) + " in a tick");
            double d = Math.sqrt(seer.distanceToSqr(heart.getX() + 0.5, heart.getY(), heart.getZ() + 0.5));
            long t = helper.getTick();
            if (t % 40 == 0) Kit.log("dt11 tick " + t + ": " + String.format("%.1f", d) + " from the scene, " + Detective.panicForTests(seer) + ", " + seer.debugLine());
            if (d >= start[0] + 4.0) {
                Kit.log("dt11 got away: " + String.format("%.1f", start[0]) + " -> " + String.format("%.1f", d) + ", the longest step " + String.format("%.2f", most[0]));
                helper.succeed();
                return;
            }
            if (t > 560) helper.fail("the witness didn't get away: " + String.format("%.1f", start[0]) + " -> " + String.format("%.1f", d) + "; " + seer.debugLine());
        });
    }

    // ============================================================ dt12: a constable's search, and a polite no

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt12_search")
    public static void dt12_search(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14220000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1);
        victim.earn(15);
        BlockPos home = heart.offset(-10, 0, 10);
        culprit.setHome(home);
        BlockPos chest = home.offset(1, 0, 0);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ServerPlayer cop = helper.makeMockServerPlayerInLevel();
        ServerPlayer nosy = helper.makeMockServerPlayerInLevel();
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            ItemStack loot = new ItemStack(Items.GOLD_NUGGET, 3);
            Detective.markForTests(loot, m.id);
            if (level.getBlockEntity(chest) instanceof Container c) { c.setItem(4, loot); c.setChanged(); }
            UUID village = culprit.ownerId();
            nosy.moveTo(culprit.getX() + 1, culprit.getY(), culprit.getZ());
            String no = Detective.searchForTests(culprit, nosy);
            Kit.log("dt12 not the police: " + no);
            helper.assertTrue(containsAny(no, Lines.SEARCH_NOT_POLICE) && !Detective.searchingForTests(nosy.getUUID()), "a polite no: " + no);
            cop.getInventory().add(Detective.badgeForTests(village, cop.getName().getString()));
            helper.assertTrue(Detective.policeForTests(village, cop), "a badge sworn to the town makes the police");
            cop.moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
            String ok = Detective.searchForTests(culprit, cop);
            Kit.log("dt12 the constable: " + ok);
            helper.assertTrue(Detective.searchingForTests(cop.getUUID()), "the search is under way");
            Detective.searchAllForTests(cop);
            boolean bagged = false;
            for (int i = 0; i < cop.getInventory().getContainerSize(); i++) {
                ItemStack s = cop.getInventory().getItem(i);
                if (EvidenceBagItem.sealed(s) && EvidenceBagItem.tag(s).getInt("case") == m.id) bagged = true;
            }
            helper.assertTrue(bagged, "what was hidden is bagged and tagged to the case");
            helper.assertTrue(m.notes().stream().anyMatch(n -> n.text.contains("searched") && n.text.contains("found")), "and the search is on the board");
            log("dt12", m);
            helper.succeed();
        });
    }

    // ============================================================ dt13: the ditched outfit

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt13_ditched")
    public static void dt13_ditched(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14240000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 6);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), seer = folk.get(2);
        victim.earn(20);
        culprit.setHome(heart.offset(18, 0, 0));
        place(culprit, heart.offset(1, 0, 0));
        place(seer, heart.offset(6, 0, 0));
        face(seer, culprit);
        // A hedge on the way home, to stuff the clothes into.
        for (int dz = -1; dz <= 1; dz++) level.setBlock(heart.offset(9, 0, dz + 2), Blocks.OAK_LEAVES.defaultBlockState(), 3);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        helper.runAtTickTime(20, () -> {
            Detective.onlyCluesForTests(java.util.Set.of("ditched", "witness"));
            Detective.profileForTests(EvidencePlan.Profile.MEDIUM);
            Mystery m;
            try {
                m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            } finally {
                Detective.onlyCluesForTests(null);
                Detective.profileForTests(null);
            }
            log("dt13", m);
            Mystery.Clue ditched = null;
            for (Mystery.Clue c : m.clues()) if (c.kind.equals("ditched")) ditched = c;
            helper.assertTrue(ditched != null, "the outfit was ditched");
            helper.assertTrue(Lead.allAdmit(ditched.leads, m.truth()) && ditched.text.contains(m.truth().trade().isEmpty() ? "plain clothes" : m.truth().outfit()),
                "the clothes the culprit wore: " + ditched.text);
            for (Mystery.Sighting s : m.sightings()) {
                if (s.recall.outfitSeen) helper.assertTrue(s.recall.trade.equals(m.truth().trade()), "and the witness saw those same clothes: " + s.recall.outfit);
            }
            BlockPos bundle = null;
            for (BlockPos q : BlockPos.betweenClosed(heart.offset(-2, -2, -6), heart.offset(20, 3, 6))) {
                var st = level.getBlockState(q);
                if (st.getBlock() instanceof com.jrpetty.mcassistant.block.ClueBlock
                    && st.getValue(com.jrpetty.mcassistant.block.ClueBlock.TRACE) == com.jrpetty.mcassistant.block.ClueBlock.Trace.BUNDLE) bundle = q.immutable();
            }
            helper.assertTrue(bundle != null, "the bundle lies in the world to be found");
            Kit.log("dt13 the bundle at " + bundle + ", " + Math.sqrt(bundle.distSqr(heart.offset(9, 0, 2))) + " from the hedge");
            p.moveTo(bundle.getX() + 1.5, bundle.getY(), bundle.getZ());
            com.jrpetty.mcassistant.entity.Breadcrumbs.examine(level, p, bundle, level.getBlockState(bundle));
            boolean bagged = false;
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (EvidenceBagItem.sealed(s) && EvidenceBagItem.tag(s).getString("kind").equals("cloth")) bagged = true;
            }
            helper.assertTrue(bagged && ditched.found(), "found, and bagged as evidence");
            helper.succeed();
        });
    }

    // ============================================================ dt14: alibis, borne out or not

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt14_alibi")
    public static void dt14_alibi(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14260000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 9);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(4), culprit = folk.get(1), innocent = folk.get(7);   // 7 and 0 are both farmers
        victim.earn(20);
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            String clean = Detective.askForTests(innocent, p, "Where were you when it happened?");
            UUID friendId = Detective.alibisForTests(m).get(innocent.getUUID());
            Kit.log("dt14 the innocent: " + clean + " (friend " + friendId + ")");
            helper.assertTrue(friendId != null, "the innocent named who it was with");
            VillageFolkEntity friend = null;
            for (VillageFolkEntity o : folk) if (o.getUUID().equals(friendId)) friend = o;
            helper.assertTrue(friend != null && clean.contains(friend.displayNameCap()), "by name: " + clean);
            String yes = Detective.askForTests(friend, p, "Can you vouch for anyone, at the time?");
            Kit.log("dt14 the innocent's friend: " + yes);
            helper.assertTrue(containsAny(yes, Lines.ALIBI_TRUE) && yes.contains(innocent.displayNameCap()), "the friend bears it out: " + yes);
            // The culprit, asked till it names a friend (now and then it does); the friend won't bear it out.
            String lie = "";
            for (int i = 0; i < 20 && !Detective.alibisForTests(m).containsKey(culprit.getUUID()); i++) lie = Detective.askForTests(culprit, p, "Where were you when it happened?");
            UUID theirs = Detective.alibisForTests(m).get(culprit.getUUID());
            Kit.log("dt14 the culprit: " + lie + " (friend " + theirs + ")");
            helper.assertTrue(theirs != null, "the culprit named a friend for an alibi");
            VillageFolkEntity named = null;
            for (VillageFolkEntity o : folk) if (o.getUUID().equals(theirs)) named = o;
            helper.assertTrue(named != null, "a folk of the town");
            String no = Detective.askForTests(named, p, "Can you vouch for anyone, at the time?");
            Kit.log("dt14 the culprit's friend: " + no);
            helper.assertTrue(no.contains(culprit.displayNameCap()) && containsAny(no, Lines.ALIBI_FALSE), "the friend can't bear it out: " + no);
            helper.assertTrue(m.notes().stream().anyMatch(n -> n.text.contains("alibi doesn't hold")), "and the board has it");
            helper.succeed();
        });
    }

    // ============================================================ dt15: the watch hangs a crime board

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dt15_board_hung")
    public static void dt15_board_hung(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14280000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 4);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        UUID village = folk.get(0).ownerId();
        // A watch house: a room of stone, five by five inside, a roof, a door gap on the south.
        BlockPos wh = heart.offset(-18, 0, -18);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = 0; dy <= 4; dy++) {
            boolean wall = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            BlockPos q = wh.offset(dx, dy, dz);
            if (dy == 4) level.setBlock(q, Blocks.STONE_BRICKS.defaultBlockState(), 3);
            else if (wall && !(dz == 3 && dx == 0 && dy < 2)) level.setBlock(q, Blocks.STONE_BRICKS.defaultBlockState(), 3);
        }
        Villages.builtAtForTests(village, "watchhouse", wh);
        BlockPos chest = heart.offset(3, 0, 3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        com.jrpetty.mcassistant.entity.ZoneChests.mark(level, chest);
        if (level.getBlockEntity(chest) instanceof Container c) {
            c.setItem(0, new ItemStack(Items.OAK_PLANKS, 8));
            c.setItem(1, new ItemStack(Items.PAPER, 4));
        }
        helper.runAtTickTime(20, () -> {
            Detective.hangBoardForTests(level, village);
            BlockPos board = null;
            for (BlockPos q : BlockPos.betweenClosed(wh.offset(-3, 0, -3), wh.offset(3, 4, 3))) {
                if (level.getBlockState(q).getBlock() instanceof com.jrpetty.mcassistant.block.CrimeBoardBlock) board = q.immutable();
            }
            helper.assertTrue(board != null, "a crime board hangs in the watch house");
            Direction d = level.getBlockState(board).getValue(com.jrpetty.mcassistant.block.CrimeBoardBlock.FACING);
            Kit.log("dt15 the board at " + board + " facing " + d);
            helper.assertTrue(level.getBlockState(board.relative(d.getOpposite())).isCollisionShapeFullBlock(level, board.relative(d.getOpposite())),
                "on a wall");
            helper.assertTrue(level.getBlockState(board.relative(d)).isAir() && level.getBlockState(board.below()).isAir(), "at head height, blocking nothing");
            int planks = 0, paper = 0;
            if (level.getBlockEntity(chest) instanceof Container c) for (int i = 0; i < c.getContainerSize(); i++) {
                if (c.getItem(i).is(Items.OAK_PLANKS)) planks += c.getItem(i).getCount();
                if (c.getItem(i).is(Items.PAPER)) paper += c.getItem(i).getCount();
            }
            helper.assertTrue(paper == 3, "billed to the stores: " + planks + " planks, " + paper + " paper left");
            Detective.hangBoardForTests(level, village);
            int boards = 0;
            for (BlockPos q : BlockPos.betweenClosed(wh.offset(-3, 0, -3), wh.offset(3, 4, 3))) if (level.getBlockState(q).getBlock() instanceof com.jrpetty.mcassistant.block.CrimeBoardBlock) boards++;
            helper.assertTrue(boards == 1, "and only the one");
            helper.succeed();
        });
    }

    // ============================================================ dt16: a body rests on the ground, never perched on an edge

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "dt16_body_rests")
    public static void dt16_body_rests(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14300000;
        start(level, x, 20);
        BlockPos centre = flat(level, x, Z, 16);
        // Off the town's heart (its paths), on plain ground of the test's own: grass under, air above.
        BlockPos heart = centre.offset(8, 0, 6);
        for (int dx = -5; dx <= 5; dx++)
            for (int dz = -8; dz <= 5; dz++) {
                level.setBlock(heart.offset(dx, -1, dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
                level.setBlock(heart.offset(dx, 0, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        // A step a block high from z + 1 on: one folk falls just short of it (its box over the edge), one on flat ground.
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = 1; dz <= 4; dz++) level.setBlock(heart.offset(dx, 0, dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
        // Raised off to the side (the raising leaves its own block where it stands), then put in place.
        VillageFolkEntity edge = VillageFolkSpawnerBlock.raise(level, centre.offset(-8, 0, -8), 0.0F);
        VillageFolkEntity open = VillageFolkSpawnerBlock.raise(level, centre.offset(-10, 0, -8), 0.0F);
        helper.assertTrue(edge != null && open != null, "two folk");
        still(edge, Direction.EAST);
        still(open, Direction.EAST);
        edge.moveTo(heart.getX() + 0.5, heart.getY() + 1, heart.getZ() + 0.88, Direction.EAST.toYRot(), 0F);
        open.moveTo(heart.getX() + 0.5, heart.getY(), heart.getZ() - 5.5, Direction.EAST.toYRot(), 0F);
        helper.runAtTickTime(5, () -> {
            edge.hurt(level.damageSources().generic(), 1000.0F);
            open.hurt(level.damageSources().generic(), 1000.0F);
        });
        helper.runAtTickTime(80, () -> {
            List<BodyEntity> near = Bodies.near(level, heart, 2.5);
            List<BodyEntity> far = Bodies.near(level, heart.offset(0, 0, -6), 2.5);
            helper.assertTrue(!near.isEmpty() && !far.isEmpty(), "both left bodies");
            BodyEntity b = near.get(0), f = far.get(0);
            CompoundTag bi = b.info(), fi = f.info();
            Kit.log("dt16 edge body at " + b.position() + " tilt " + bi.getFloat("tilt") + " roll " + bi.getFloat("roll") + " lift " + bi.getFloat("lift")
                + "; flat body at " + f.position() + " tilt " + fi.getFloat("tilt") + " roll " + fi.getFloat("roll") + " lift " + fi.getFloat("lift"));
            helper.assertTrue(Math.abs(b.getY() - heart.getY()) < 0.05, "slid off the edge onto the ground under it: " + b.getY() + " vs " + heart.getY());
            helper.assertTrue(b.getZ() < heart.getZ() + 1 - 0.29, "its box clear of the step: " + b.getZ());
            helper.assertTrue(bi.getFloat("lift") < 0.3, "lying low, not hovering: lift " + bi.getFloat("lift"));
            helper.assertTrue(Math.abs(f.getY() - heart.getY()) < 0.05 && Math.abs(fi.getFloat("tilt")) < 0.5 && Math.abs(fi.getFloat("roll")) < 0.5
                && Math.abs(fi.getFloat("lift")) < 0.05, "flat on flat ground");
            helper.succeed();
        });
    }

    // ============================================================ dt17: a culprit in bed gets up for its plan

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "dt17_rises")
    public static void dt17_rises(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14320000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 15000L);                                          // night: abed, as folk are
        List<VillageFolkEntity> folk = town(helper, level, heart, 4);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity culprit = folk.get(1), victim = folk.get(0);
        culprit.setNoAi(false);
        place(victim, heart);
        BlockPos bed = heart.offset(6, 0, 0);
        level.setBlock(bed, Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART,
            net.minecraft.world.level.block.state.properties.BedPart.HEAD), 3);
        int[] before = { -1 };
        helper.runAtTickTime(10, () -> {
            culprit.startSleeping(bed);
            helper.assertTrue(culprit.isSleeping(), "it went to bed");
            before[0] = Detective.casesForTests(culprit.ownerId()).size();
            helper.assertTrue(Detective.planForTests(level, culprit, Mystery.Kind.ASSAULT, victim), "with a plan for the night");
        });
        helper.onEachTick(() -> {
            if (before[0] < 0) return;
            if (Detective.casesForTests(culprit.ownerId()).size() > before[0]) {
                helper.assertTrue(!culprit.isSleeping(), "it got up and did it");
                helper.succeed();
                return;
            }
            if (helper.getTick() > 1150) helper.fail("still " + (culprit.isSleeping() ? "asleep" : "awake, not done") + " at " + culprit.blockPosition());
        });
    }

    // ============================================================ dt18: from the crime to the court's verdict

    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "dt18_court")
    public static void dt18_court(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14340000;
        start(level, x, 40);
        BlockPos heart = flat(level, x, Z, 30);
        at(level, 3000L);
        List<VillageFolkEntity> folk = town(helper, level, heart, 7);
        for (VillageFolkEntity f : folk) still(f, Direction.NORTH);
        VillageFolkEntity victim = folk.get(0), culprit = folk.get(1), guard = folk.get(6);
        guard.setJob(StationTask.GUARD);
        guard.setNoAi(false);
        culprit.setNoAi(false);
        victim.earn(15);
        Detective.hurryForTests(true);
        ServerPlayer cop = helper.makeMockServerPlayerInLevel();
        int[] id = { -1 };
        helper.runAtTickTime(20, () -> {
            Mystery m = Detective.commitForTests(level, culprit, Mystery.Kind.PICKPOCKET, victim, null);
            Detective.reportForTests(level, m);
            id[0] = m.id;
            UUID village = culprit.ownerId();
            cop.getInventory().add(Detective.badgeForTests(village, cop.getName().getString()));
            // The constable works it: every clue found, then the culprit asked and accused.
            for (Mystery.Clue c : m.clues()) Detective.findForTests(level, m, c, cop);
            cop.moveTo(culprit.getX() + 1, culprit.getY(), culprit.getZ());
            Kit.log("dt18 asked: " + Detective.askForTests(culprit, cop, "Where were you when it happened?"));
            String said = Detective.accuseForTests(level, culprit, cop, m);
            Kit.log("dt18 accused: " + said + " -> " + m.status() + ", accused " + m.accused());
            helper.assertTrue(culprit.getUUID().equals(m.accused()), "the accusation names the culprit");
        });
        helper.onEachTick(() -> {
            if (id[0] < 0) return;
            Mystery m = Detective.caseForTests(id[0]);
            long t = helper.getTick();
            if (t % 20 == 0) Detective.roundForTests(level);
            if (t % 200 == 0) Kit.log("dt18 tick " + t + ": " + m.status() + ", verdict '" + m.verdict() + "'");
            if (m.status() == Mystery.Status.SOLVED) {
                log("dt18", m);
                helper.assertTrue(m.verdict().startsWith("Guilty"), "the court found it guilty: " + m.verdict());
                helper.assertTrue(m.notes().stream().anyMatch(n -> n.text.contains("arrested")), "the watch took it in first");
                helper.assertTrue(m.notes().stream().anyMatch(n -> n.text.startsWith("The court found")), "and the verdict is on the board");
                Detective.hurryForTests(false);
                helper.succeed();
                return;
            }
            if (t > 2900) { log("dt18", m); Detective.hurryForTests(false); helper.fail("still " + m.status() + " after " + t / 20 + " s"); }
        });
    }
}
