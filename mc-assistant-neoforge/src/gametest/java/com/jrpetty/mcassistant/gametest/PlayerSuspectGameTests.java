package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.JusticeConfig;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Assize;
import com.jrpetty.mcassistant.entity.Belonging;
import com.jrpetty.mcassistant.entity.CrimeBoard;
import com.jrpetty.mcassistant.entity.Detective;
import com.jrpetty.mcassistant.entity.Jail;
import com.jrpetty.mcassistant.entity.Justice;
import com.jrpetty.mcassistant.entity.Mystery;
import com.jrpetty.mcassistant.entity.PlayerLaw;
import com.jrpetty.mcassistant.entity.PlayerSuspects;
import com.jrpetty.mcassistant.entity.PlayerTrail;
import com.jrpetty.mcassistant.entity.Restraint;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.item.DetectiveItems;
import com.jrpetty.mcassistant.village.Ledger;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [suspects] Players as suspects in the detective game: a crime by a player that no folk saw plainly becomes a detective
 * case with the player its culprit; the players in town at the hour are on its list; a sworn player detective questions
 * them (a lie a witness can give the lie to is a slip; the truth a witness bears out clears an innocent), searches them
 * (with consent, or with a warrant after a refusal), and accuses; the court's warrant, the walk to the cells, the court by
 * the case's own evidence, the sentence. An offline suspect's warrant waits; a witnessed crime stays with the old justice
 * path; a detective on its own case's list can't run it. Each on its own ground (x 21,100,000 on, z 61,300), a batch each.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class PlayerSuspectGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 61300;

    record Town(BlockPos heart, Villages.Village v, UUID id, List<VillageFolkEntity> folk, VillageFolkEntity guard) {}

    /** Flat grass, a town of so many folk (out of sight of the heart, at z+28), a guard, the law hurried. */
    private static Town town(GameTestHelper helper, ServerLevel level, int x, int folk) {
        Kit.reset(level);
        Kit.hold(level, x, Z, 60);
        Kit.prepare(level, x, Z, 60);
        Kit.noLeftoverPlayers(level);
        BlockPos ground = Kit.surface(level, x, Z);
        int y = ground.getY();
        for (int dx = -50; dx <= 50; dx++) {
            for (int dz = -35; dz <= 35; dz++) {
                level.setBlock(new BlockPos(x + dx, y - 2, Z + dz), Blocks.DIRT.defaultBlockState(), 2);
                level.setBlock(new BlockPos(x + dx, y - 1, Z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                for (int h = 0; h <= 12; h++) level.setBlock(new BlockPos(x + dx, y + h, Z + dz), Blocks.AIR.defaultBlockState(), 2);
            }
        }
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 3000L);
        level.setWeatherParameters(6000, 0, false, false);
        List<VillageFolkEntity> out = new ArrayList<>();
        for (int i = 0; i < folk; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, new BlockPos(x - 6 + i * 3, y, Z + 28), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised");
            f.ensurePersona();
            f.setNoAi(true);
            f.setJob(StationTask.FARM);
            out.add(f);
        }
        VillageFolkEntity g = VillageFolkSpawnerBlock.raise(level, new BlockPos(x - 12, y, Z + 20), 0.0F);
        helper.assertTrue(g != null, "the guard raised");
        g.ensurePersona();
        g.setJob(StationTask.GUARD);
        g.setWorkZone(com.jrpetty.mcassistant.entity.WorkZone.around(g.blockPosition(), 8, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH));
        g.keepTradeForTests();
        g.setShift(AssistantEntity.Shift.ALWAYS);
        UUID id = out.isEmpty() ? g.ownerId() : out.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Justice.hurryForTests(true);
        Justice.creativeUnderLawForTests = true;
        JusticeConfig.jailDayMinutesForTests = 0.05;
        JusticeConfig.courtDelayForTests = 0.5;
        Detective.resetForTests();
        return new Town(new BlockPos(x, y, Z), v, id, out, g);
    }

    private static ServerPlayer player(GameTestHelper helper, BlockPos at) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        p.getInventory().clearContent();
        Belonging.resetForTests(p.getUUID());
        Justice.forgetForTests(p.getUUID());
        PlayerTrail.sampleForTests(p);
        return p;
    }

    /** A sworn special constable of the town, badge in hand. */
    private static ServerPlayer detective(GameTestHelper helper, ServerLevel level, Town t, BlockPos at) {
        ServerPlayer d = player(helper, at);
        d.getInventory().setItem(d.getInventory().selected, Detective.badgeForTests(t.id(), d.getName().getString()));
        PlayerLaw.swearNowForTests(level, t.id(), d);
        helper.assertTrue(PlayerLaw.swornForTests(t.id(), d.getUUID()), "the detective is sworn");
        return d;
    }

    private static VillageFolkEntity folkAt(GameTestHelper helper, ServerLevel level, BlockPos at, Direction looks) {
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
        helper.assertTrue(f != null, "a folk raised");
        f.ensurePersona();
        f.setNoAi(true);
        f.setJob(StationTask.FARM);
        f.setYRot(looks.toYRot());
        f.setYHeadRot(looks.toYRot());
        f.setYBodyRot(looks.toYRot());
        return f;
    }

    private static void step(ServerPlayer p) {
        if (Restraint.restrained(p)) {
            Vec3 d = p.getDeltaMovement();
            p.move(MoverType.SELF, new Vec3(d.x, 0, d.z));
        }
    }

    /** The detective case with this player its culprit, or null. */
    private static Mystery caseBy(Town t, UUID player) {
        for (Mystery m : Detective.casesForTests(t.id())) if (player.equals(m.culprit())) return m;
        return null;
    }

    private static boolean hasClue(Mystery m, String kind) {
        return m.clues().stream().anyMatch(c -> c.kind.equals(kind));
    }

    private static void log(String tag, Mystery m) {
        if (m == null) { Kit.log(tag + " (no case)"); return; }
        StringBuilder sb = new StringBuilder(tag + " case " + m.id + " " + m.kind + " " + m.status() + " culprit " + m.culpritName() + " players " + m.players().size()
            + " suspects " + m.suspects().size() + " left " + m.left().size() + " weight " + m.weight() + " jcase " + m.jcase() + "; clues:");
        for (Mystery.Clue c : m.clues()) sb.append(' ').append(c.kind).append(c.found() ? "+" : "-");
        for (Mystery.Note n : m.notes()) sb.append("\n   note: ").append(n.text);
        Kit.log(sb.toString());
    }

    /** The player killed with a sword in hand, out of everybody's plain sight; the steps after followed. */
    private static Mystery murder(GameTestHelper helper, ServerLevel level, Town t, ServerPlayer k, VillageFolkEntity victim) {
        k.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        victim.hurt(level.damageSources().playerAttack(k), 1000.0F);
        helper.assertTrue(!victim.isAlive(), "the victim is dead");
        Mystery m = caseBy(t, k.getUUID());
        helper.assertTrue(m != null && m.kind == Mystery.Kind.MURDER, "a detective case of murder, the player its culprit");
        // It walks off east: its prints laid along its steps.
        for (int i = 1; i <= 8; i++) {
            k.moveTo(k.getX() + 1.5, k.getY(), k.getZ());
            PlayerTrail.sampleForTests(k);
        }
        PlayerTrail.walkedForTests(level, k);
        return m;
    }

    // ============================================================ ps01: the whole of it

    /**
     * An unwitnessed murder by a player: no court case, a detective case, the player and an innocent player on its list,
     * its boot prints and its weapon on the file. A sworn detective (another player, not in town at the hour, so free to
     * take the case) asks the culprit where it was: it says it was with a folk who was nowhere near, who says so (a slip).
     * The innocent tells the truth, a folk bears it out: cleared. The culprit agrees to a search: the bloody sword is
     * bagged. The accusation: a warrant (the court's case), the guard's walk, the irons, the cell, the court, guilty by the
     * case's evidence, banishment for the murder; the case solved on the board.
     */
    @GameTest(template = EMPTY, timeoutTicks = 7000, batch = "ps01_whole")
    public static void ps01_whole(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 21100000;
        Town t = town(helper, level, x, 2);
        Ledger.Building jail = Jail.jailhouseForTests(level, t.v(), t.heart().offset(26, 0, 0));
        Ledger.Building court = Assize.courthouseForTests(level, t.v(), t.heart().offset(-28, 0, 0));
        helper.assertTrue(jail != null && court != null, "the jailhouse and the courthouse stand");
        VillageFolkEntity victim = folkAt(helper, level, t.heart().offset(6, 0, 0), Direction.EAST);
        VillageFolkEntity atSquare = folkAt(helper, level, t.heart().offset(-6, 0, 14), Direction.SOUTH);   // by the square; can't see the killing plainly
        ServerPlayer k = player(helper, t.heart().offset(5, 0, 0));
        ServerPlayer inn = player(helper, t.heart().offset(-6, 0, 16));     // an innocent player, chatting to that folk
        ServerPlayer d = detective(helper, level, t, t.heart().offset(400, 0, 0));   // out of town at the hour
        int[] phase = { 0 };
        int[] jc = { 0 };
        Mystery[] mm = { null };
        helper.runAtTickTime(20, () -> {
            Mystery m = murder(helper, level, t, k, victim);
            mm[0] = m;
            helper.assertTrue(Justice.against(k.getUUID()).isEmpty(), "no court case: nobody saw it plainly");
            helper.assertTrue(m.isPlayer(k.getUUID()) && m.isPlayer(inn.getUUID()) && !m.isPlayer(d.getUUID()), "the players in town on its list, the detective not");
            helper.assertTrue(hasClue(m, "weapon_person") && hasClue(m, "footprints") && hasClue(m, "wound"), "the weapon, the prints, the wound on the file");
            helper.assertTrue(k.getMainHandItem().is(Items.IRON_SWORD) && Detective.caseOfForTests(k.getMainHandItem()) == m.id, "the sword has blood on it (the case's mark)");
            Detective.reportForTests(level, m);
            // The board: the players on its list, with their faces.
            CompoundTag board = CrimeBoard.buildForTests(d, t.v());
            helper.assertTrue(board.toString().contains("player:1b"), "player suspects on the board: " + board.toString().length());
            // The detective comes into town and takes the case.
            d.moveTo(k.getX() - 3, k.getY(), k.getZ());
            CompoundTag a = new CompoundTag();
            a.putInt("case", m.id);
            CrimeBoard.actForTests(d, "take", a);
            helper.assertTrue(d.getUUID().equals(m.investigator()), "the detective has the case");
            // Where were you?
            String said = PlayerSuspects.askForTests(level, d, k, m);
            helper.assertTrue(PlayerSuspects.askedForTests(k.getUUID()), "the culprit is asked: " + said);
            PlayerSuspects.answerForTests(k, "with", atSquare.getStringUUID());   // a lie: that folk was nowhere near, and says so
            helper.assertTrue(m.slips().contains(k.getUUID()), "the lie given the lie: a slip: " + m.answers());
            d.moveTo(inn.getX() + 2, inn.getY(), inn.getZ());
            PlayerSuspects.askForTests(level, d, inn, m);
            PlayerSuspects.answerForTests(inn, "with", atSquare.getStringUUID());
            helper.assertTrue(m.cleared().contains(inn.getUUID()), "the innocent's truth borne out: cleared: " + m.answers());
            helper.assertTrue(m.left().stream().noneMatch(f -> f.id().equals(inn.getUUID())), "off the list");
            // The search, with consent.
            d.moveTo(k.getX() - 2, k.getY(), k.getZ());
            PlayerSuspects.askSearchForTests(level, d, k, m);
            PlayerSuspects.consentForTests(k, true);
            helper.assertTrue(!k.getInventory().items.stream().anyMatch(s -> s.is(Items.IRON_SWORD)), "the bloody sword taken");
            helper.assertTrue(d.getInventory().items.stream().anyMatch(s -> s.is(DetectiveItems.EVIDENCE_BAG.get())), "bagged for the detective");
            helper.assertTrue(m.clues().stream().anyMatch(c -> c.kind.equals("weapon_person") && c.found()), "the weapon clue found");
            // The accusation.
            String acc = PlayerSuspects.accuseForTests(level, d, k, m);
            log("ps01 accused: " + acc, m);
            helper.assertTrue(k.getUUID().equals(m.accused()) && m.jcase() > 0, "named, and a warrant");
            Justice.JCase c = Justice.get(m.jcase());
            helper.assertTrue(c != null && c.stage == Justice.Stage.WARRANT && c.charge == Justice.Charge.MURDER, "the court's warrant for murder");
            jc[0] = c.id;
            Justice.roundForTests(level, t.v());
            phase[0] = 1;
        });
        double[] longest = { 0 };
        Vec3[] last = { null };
        helper.onEachTick(() -> {
            if (phase[0] == 0) return;
            step(k);
            long tick = helper.getTick();
            if (last[0] != null && Restraint.restrained(k)) longest[0] = Math.max(longest[0], k.position().distanceTo(last[0]));
            last[0] = k.position();
            Justice.JCase c = Justice.get(jc[0]);
            if (phase[0] == 1 && Jail.held(k.getUUID())) {
                phase[0] = 2;
                Kit.log("ps01 held at tick " + tick + "; longest step " + longest[0] + "; " + Justice.caseLine(c));
                helper.assertTrue(longest[0] < 1.6, "walked, never jumped: " + longest[0]);
                Assize.sitNowForTests(level, c.id);
            }
            if (phase[0] == 2 && c.stage == Justice.Stage.CONVICTED) {
                Detective.roundForTests(level);
                Mystery m = mm[0];
                for (String l : c.transcript) Kit.log("ps01 court: " + l);
                log("ps01 done", m);
                Kit.noLeftoverPlayers(level);
                helper.assertTrue(c.sentence.contains("banishment"), "banished for the murder: " + c.sentence);
                helper.assertTrue(m.status() == Mystery.Status.SOLVED && m.verdict().startsWith("Guilty"), "the case solved: " + m.status() + " " + m.verdict());
                helper.assertTrue(!Justice.convictions(k.getUUID()).isEmpty(), "on the record");
                helper.succeed();
            }
            if (phase[0] == 2 && c.stage == Justice.Stage.ACQUITTED) { Kit.noLeftoverPlayers(level); helper.fail("acquitted: " + Justice.caseLine(c)); }
            if (tick > 6900) { Kit.noLeftoverPlayers(level); log("ps01 stuck", mm[0]); helper.fail("ps01 stuck at phase " + phase[0] + ": " + Justice.caseLine(c)
                + " guard " + Justice.officerTaskForTests(t.guard()) + " at " + t.guard().blockPosition().toShortString() + " player at " + k.blockPosition().toShortString()); }
        });
    }

    // ============================================================ ps02: an innocent player cleared, a wrong accusation

    /**
     * An innocent player in town at the hour is on the list. It says truly where it was, with a folk who bears it out:
     * cleared. A detective who accuses it anyway is wrong: a strike against the detective, no warrant against the innocent.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "ps02_innocent")
    public static void ps02_innocent(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 21103000;
        Town t = town(helper, level, x, 2);
        VillageFolkEntity victim = folkAt(helper, level, t.heart().offset(6, 0, 0), Direction.EAST);
        VillageFolkEntity friend = folkAt(helper, level, t.heart().offset(-20, 0, -20), Direction.NORTH);
        ServerPlayer k = player(helper, t.heart().offset(5, 0, 0));
        ServerPlayer inn = player(helper, t.heart().offset(-20, 0, -18));
        ServerPlayer d = detective(helper, level, t, t.heart().offset(400, 0, 0));
        helper.runAtTickTime(20, () -> {
            Mystery m = murder(helper, level, t, k, victim);
            Detective.reportForTests(level, m);
            helper.assertTrue(m.isPlayer(inn.getUUID()), "the innocent player is on the list");
            d.moveTo(inn.getX() + 2, inn.getY(), inn.getZ());
            PlayerSuspects.askForTests(level, d, inn, m);
            PlayerSuspects.answerForTests(inn, "with", friend.getStringUUID());
            helper.assertTrue(m.cleared().contains(inn.getUUID()) && !m.slips().contains(inn.getUUID()), "cleared, no slip: " + m.answers());
            int before = Detective.playerForTests(d.getUUID()).getInt("strikes:" + t.id());
            String said = PlayerSuspects.accuseForTests(level, d, inn, m);
            int after = Detective.playerForTests(d.getUUID()).getInt("strikes:" + t.id());
            log("ps02 " + said, m);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(after == before + 1, "a strike against the accuser: " + before + " -> " + after);
            helper.assertTrue(m.jcase() == 0 && Justice.against(inn.getUUID()).isEmpty() && m.accused() == null, "no warrant for the innocent");
            helper.succeed();
        });
    }

    // ============================================================ ps08: the answers on the detective's own screen

    /**
     * The detective has the suspect's page open while it asks: the question goes on it at once with the suspect still
     * thinking, then the suspect's answer in its own words and what the file makes of it; then the search asked, agreed
     * to, and what was turned out. All on the page, not only in chat.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "ps08_page")
    public static void ps08_answers_on_page(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 21124000;
        Town t = town(helper, level, x, 2);
        VillageFolkEntity victim = folkAt(helper, level, t.heart().offset(6, 0, 0), Direction.EAST);
        VillageFolkEntity friend = folkAt(helper, level, t.heart().offset(-20, 0, -20), Direction.NORTH);
        ServerPlayer k = player(helper, t.heart().offset(5, 0, 0));
        ServerPlayer inn = player(helper, t.heart().offset(-20, 0, -18));
        ServerPlayer d = detective(helper, level, t, t.heart().offset(400, 0, 0));
        helper.runAtTickTime(20, () -> {
            Mystery m = murder(helper, level, t, k, victim);
            Detective.reportForTests(level, m);
            d.moveTo(inn.getX() + 2, inn.getY(), inn.getZ());
            com.jrpetty.mcassistant.entity.PlayerLife.open(d, "suspect", com.jrpetty.mcassistant.entity.LifePage.args("who", inn.getStringUUID()));
            PlayerSuspects.askForTests(level, d, inn, m);
            String page = com.jrpetty.mcassistant.entity.PlayerLife.pageForTests(d).toString();
            helper.assertTrue(page.contains("What was said") && page.contains("thinking about where they were"), "the question on the page, waiting: " + page);
            PlayerSuspects.answerForTests(inn, "with", friend.getStringUUID());
            page = com.jrpetty.mcassistant.entity.PlayerLife.pageForTests(d).toString();
            helper.assertTrue(page.contains("I was with " + friend.displayNameCap()), "the answer in their words on the page: " + page);
            helper.assertTrue(page.contains("The file: ") && !page.contains("thinking about where they were"), "what the file makes of it, no longer waiting: " + page);
            PlayerSuspects.askSearchForTests(level, d, inn, m);
            PlayerSuspects.consentForTests(inn, true);
            page = com.jrpetty.mcassistant.entity.PlayerLife.pageForTests(d).toString();
            helper.assertTrue(page.contains("Go on, then.") && page.contains("Turned out: "), "the search's answer and what was turned out: " + page);
            Kit.noLeftoverPlayers(level);
            helper.succeed();
        });
    }

    // ============================================================ ps03: a search refused, then a warrant

    /**
     * Asked to be searched, the culprit refuses: on the file (a weight, not a conviction), and with grounds (it is on the
     * list the found clues leave) the watch sends a guard with a warrant, who walks up and searches it anyway: the sword.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "ps03_refused")
    public static void ps03_refused(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 21106000;
        Town t = town(helper, level, x, 2);
        VillageFolkEntity victim = folkAt(helper, level, t.heart().offset(6, 0, 0), Direction.EAST);
        ServerPlayer k = player(helper, t.heart().offset(5, 0, 0));
        ServerPlayer d = detective(helper, level, t, t.heart().offset(400, 0, 0));
        Mystery[] mm = { null };
        int[] phase = { 0 };
        helper.runAtTickTime(20, () -> {
            Mystery m = murder(helper, level, t, k, victim);
            mm[0] = m;
            Detective.reportForTests(level, m);
            k.moveTo(t.heart().getX() + 2, t.heart().getY(), t.heart().getZ() + 8);   // stood still somewhere the guard can reach
            d.moveTo(k.getX() - 2, k.getY(), k.getZ());
            for (Mystery.Clue c : m.clues()) if (c.kind.equals("footprints")) Detective.findForTests(level, m, c, d);   // grounds: its prints
            PlayerSuspects.askSearchForTests(level, d, k, m);
            helper.assertTrue(PlayerSuspects.searchAskedForTests(k.getUUID()), "the culprit is asked");
            PlayerSuspects.consentForTests(k, false);
            log("ps03 refused", m);
            helper.assertTrue(m.refused().getOrDefault(k.getUUID(), 0) == 1, "the refusal on the file");
            helper.assertTrue(k.getInventory().items.stream().anyMatch(s -> s.is(Items.IRON_SWORD)), "nothing taken without consent or warrant");
            helper.assertTrue("SEARCH_WARRANT".equals(PlayerSuspects.guardJobForTests(t.guard())), "the watch sends a guard with a warrant: " + PlayerSuspects.guardJobForTests(t.guard()));
            phase[0] = 1;
        });
        helper.onEachTick(() -> {
            if (phase[0] != 1) return;
            Mystery m = mm[0];
            if (!k.getInventory().items.stream().anyMatch(s -> s.is(Items.IRON_SWORD))) {
                log("ps03 searched on a warrant", m);
                Kit.noLeftoverPlayers(level);
                helper.assertTrue(m.clues().stream().anyMatch(c -> c.kind.equals("weapon_person") && c.found()), "the weapon found on the warrant");
                helper.assertTrue(m.notes().stream().anyMatch(n -> n.text.contains("with a warrant")), "the search on the file, with its warrant");
                helper.succeed();
            }
            if (helper.getTick() > 2300) { Kit.noLeftoverPlayers(level); log("ps03 stuck", m); helper.fail("never searched: guard " + PlayerSuspects.guardJobForTests(t.guard())
                + " at " + t.guard().blockPosition().toShortString()); }
        });
    }

    // ============================================================ ps04: the suspect offline: the warrant waits

    /** Accused, then gone offline: the warrant stands and nobody is sent; back in town, the guard goes for it. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "ps04_offline")
    public static void ps04_offline(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 21109000;
        Town t = town(helper, level, x, 2);
        VillageFolkEntity victim = folkAt(helper, level, t.heart().offset(6, 0, 0), Direction.EAST);
        ServerPlayer k = player(helper, t.heart().offset(5, 0, 0));
        ServerPlayer d = detective(helper, level, t, t.heart().offset(400, 0, 0));
        GameProfile profile = k.getGameProfile();
        int[] jc = { 0 };
        helper.runAtTickTime(20, () -> {
            Mystery m = murder(helper, level, t, k, victim);
            Detective.reportForTests(level, m);
            d.moveTo(k.getX() - 2, k.getY(), k.getZ());
            PlayerSuspects.accuseForTests(level, d, k, m);
            helper.assertTrue(m.jcase() > 0, "a warrant");
            jc[0] = m.jcase();
            level.getServer().getPlayerList().remove(k);                     // off it goes
            for (int i = 0; i < 4; i++) Justice.roundForTests(level, t.v());
            helper.assertTrue(Justice.get(jc[0]).stage == Justice.Stage.WARRANT, "the warrant stands");
            helper.assertTrue(Justice.officerTaskForTests(t.guard()).isEmpty(), "nobody sent for a player who isn't here");
        });
        helper.runAtTickTime(60, () -> {
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            ServerPlayer back = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            Connection conn = new Connection(PacketFlow.SERVERBOUND);
            new io.netty.channel.embedded.EmbeddedChannel(conn);
            level.getServer().getPlayerList().placeNewPlayer(conn, back, cookie);
            back.teleportTo(level, t.heart().getX() + 3.5, t.heart().getY(), t.heart().getZ() + 0.5, 0F, 0F);
            Justice.roundForTests(level, t.v());
            String task = Justice.officerTaskForTests(t.guard());
            Kit.log("ps04 back online: guard " + task + "; " + Justice.caseLine(Justice.get(jc[0])));
            level.getServer().getPlayerList().remove(back);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue("GO".equals(task), "back in town, the guard goes with the warrant: " + task);
            helper.succeed();
        });
    }

    // ============================================================ ps05: seen plainly: the old way, one case

    /** A folk sees the killing plainly: the court's case with the folk its witness, as before, and no detective case. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "ps05_witnessed")
    public static void ps05_witnessed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 21112000;
        Town t = town(helper, level, x, 2);
        VillageFolkEntity victim = folkAt(helper, level, t.heart().offset(6, 0, 0), Direction.EAST);
        VillageFolkEntity w = folkAt(helper, level, t.heart().offset(5, 0, 5), Direction.NORTH);
        ServerPlayer k = player(helper, t.heart().offset(5, 0, 0));
        helper.runAtTickTime(20, () -> {
            k.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            victim.hurt(level.damageSources().playerAttack(k), 1000.0F);
            Justice.JCase c = null;
            for (Justice.JCase o : Justice.against(k.getUUID())) if (o.charge.killing()) c = o;
            Mystery m = caseBy(t, k.getUUID());
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(c != null && c.witnesses.stream().anyMatch(x2 -> x2.id.equals(w.getUUID())), "the court's case, the folk its witness");
            helper.assertTrue(m == null, "no detective case as well");
            helper.assertTrue(Detective.caseOfForTests(k.getMainHandItem()) == 0, "nothing marked for a case that isn't");
            helper.succeed();
        });
    }

    // ============================================================ ps06: the detective on its own case's list

    /**
     * A sworn detective does the deed itself, unseen. On its case's list, it can't take the case: the watch keeps it. An
     * innocent sworn detective, cleared by its alibi, can.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "ps06_own_case")
    public static void ps06_own_case(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 21115000;
        Town t = town(helper, level, x, 2);
        VillageFolkEntity victim = folkAt(helper, level, t.heart().offset(6, 0, 0), Direction.EAST);
        VillageFolkEntity friend = folkAt(helper, level, t.heart().offset(-20, 0, -20), Direction.NORTH);
        ServerPlayer d = detective(helper, level, t, t.heart().offset(5, 0, 0));
        ServerPlayer other = detective(helper, level, t, t.heart().offset(-20, 0, -18));
        helper.runAtTickTime(20, () -> {
            Mystery m = murder(helper, level, t, d, victim);
            Detective.reportForTests(level, m);
            CompoundTag a = new CompoundTag();
            a.putInt("case", m.id);
            CrimeBoard.actForTests(d, "take", a);
            helper.assertTrue(!d.getUUID().equals(m.investigator()), "the culprit-detective can't take its own case");
            helper.assertTrue(!PlayerSuspects.mayTakeForTests(m, d.getUUID()), "on its list");
            CrimeBoard.actForTests(other, "take", a);
            helper.assertTrue(!other.getUUID().equals(m.investigator()), "nor the other sworn player, on the list too, till cleared");
            // The other is asked by the watch's book (a sworn colleague asks), says truly it was with its friend: cleared.
            d.moveTo(other.getX() + 2, other.getY(), other.getZ());
            PlayerSuspects.askForTests(level, d, other, m);
            PlayerSuspects.answerForTests(other, "with", friend.getStringUUID());
            CrimeBoard.actForTests(other, "take", a);
            log("ps06", m);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(m.cleared().contains(other.getUUID()) && other.getUUID().equals(m.investigator()), "cleared, it may take the case");
            helper.succeed();
        });
    }

    // ============================================================ ps07: the stage: a crime by the nearest player

    /** The operators' "/village crime mystery by vandalism": the nearest player breaks the nearest window, unseen: a case. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ps07_stage")
    public static void ps07_stage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 21118000;
        Town t = town(helper, level, x, 2);
        BlockPos glass = t.heart().offset(3, 1, 3);
        level.setBlock(glass, Blocks.GLASS_PANE.defaultBlockState(), 3);
        ServerPlayer k = player(helper, t.heart().offset(2, 0, 2));
        helper.runAtTickTime(20, () -> {
            var src = level.getServer().createCommandSourceStack().withLevel(level).withPosition(k.position()).withPermission(4).withSuppressedOutput();
            level.getServer().getCommands().performPrefixedCommand(src, "village crime mystery by vandalism");
            Mystery m = caseBy(t, k.getUUID());
            log("ps07", m);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(m != null && m.kind == Mystery.Kind.VANDALISM, "a case of vandalism by the player");
            helper.assertTrue(level.getBlockState(glass).isAir(), "the window broken");
            helper.succeed();
        });
    }
}
