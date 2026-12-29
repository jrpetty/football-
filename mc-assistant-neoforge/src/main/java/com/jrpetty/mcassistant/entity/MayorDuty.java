package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.MayorDutyConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [mayorduty] Being the one who leads is a job: the order of the day (Docket), the standing duties (Duties), the town's
 * troubles (Troubles), all on the desk (DutyDesk) and all feeding the leader's approval, influence, promises and recall.
 *
 * <p><b>Every few seconds</b>, each town: its troubles' steps looked at (the stores refilled, the sick well, the bandits put
 * down), the surgery's queue walking to the hall, the strikers picketing it, and the leader seen in town (or at market, or
 * in a neighbour's town, which counts as representing it). <b>Each morning:</b> the docket drawn up (and yesterday's lapsed,
 * or taken by the steward if the leader has not been about), the duties' calendar kept, the troubles worse or new ones begun,
 * neglect and good work weighed.
 *
 * <p><b>Neglect</b> (a point for each thing ignored or missed, two for a trouble let run, worked off by doing the job): at
 * the recall mark the town gets up a petition to recall the leader (the vote the next morning, PlayerLeader.recall); at the
 * no-confidence mark the council moves it where it can (CouncilChamber.noConfidence). <b>A great leader</b> (approval at
 * three quarters five mornings running, and a trouble put right) is offered a statue or a plaque raised of the stores'
 * own stone and wood, and carries a reputation into the next election (PlayerLeader.record).
 *
 * <p><b>Away</b>, the steward decides the docket (worse, and the town notices), the troubles go on, and on coming back the
 * desk's Today tab has a "while you were away" box. In towns the folk lead the troubles come all the same and their own
 * leader settles them; the board says how.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class MayorDuty {

    private MayorDuty() {}

    /** Tests: the job stood down (every other feature's tests), stood up by MayorDutyGameTests. */
    private static volatile boolean standDown;
    static final int GREAT = 75, GREAT_DAYS = 5;

    public static void standDownForTests(boolean down) {
        standDown = down;
    }

    /** [mayormind] Is the leader's job running (the troubles with it): a strike over pay goes to it. */
    public static boolean up() {
        return !standDown && MayorDutyConfig.troubles();
    }

    public static void resetForTests() {
        DutyBook.SAID.clear();
    }

    // ------------------------------------------------------------------ the round

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        if (standDown || e.getServer().getTickCount() % 100 != 61) return;
        ServerLevel over = e.getServer().overworld();
        for (Villages.Village v : Villages.every()) {
            ServerLevel level = e.getServer().getLevel(v.dim());
            if (level == null || level != over) continue;
            com.jrpetty.mcassistant.Guard.run("the leader's job", () -> round(level, v));
        }
    }

    static void round(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (Villages.headcount(id) < 3) return;
        boolean player = DutyBook.playerLed(id);
        if (!player && !MayorDutyConfig.aiTroubles()) return;
        long day = Civics.day(level), t = level.getDayTime() % 24000L;
        if (player) {
            ServerPlayer p = DutyBook.leader(level, id);
            if (p != null && DutyBook.present(level, id)) {
                Ledger.note(id, "civic.seen", Long.toString(day));
                welcomeBack(level, v, p);
                if (MayorDutyConfig.duties()) Duties.fairTick(level, v, p);
            } else if (p != null && p.level() == level) {
                Duties.fairTick(level, v, p);
            }
            if (MayorDutyConfig.duties()) Duties.surgeryTick(level, v);
        }
        if (MayorDutyConfig.troubles()) {
            Troubles.tick(level, v);
            for (CompoundTag tr : Troubles.open(id)) if (Troubles.kind(tr) == Troubles.Kind.CRIME) Troubles.bounty(level, id, tr);
        }
        if (t >= 1000L && DutyBook.book(id).getLong("morning") != day + 1) {
            DutyBook.book(id).putLong("morning", day + 1);
            DutyBook.changed();
            morning(level, v, day);
        }
    }

    /** The morning: the troubles, the duties, the docket, then neglect and good work weighed. */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        boolean player = DutyBook.playerLed(id);
        if (MayorDutyConfig.troubles()) Troubles.morning(level, v, day);
        if (!player) return;
        if (MayorDutyConfig.duties()) Duties.morning(level, v, day);
        if (MayorDutyConfig.docket()) {
            int n = Docket.morning(level, v, day);
            Docket.ping(level, id, n);
        }
        weigh(level, v, day);
    }

    // ------------------------------------------------------------------ neglect, and good work

    static int neglect(UUID village) {
        return DutyBook.book(village).getInt("neglect");
    }

    /** Something left undone: neglect up; at the marks, a recall petition, then the council's no confidence. */
    static void neglect(ServerLevel level, UUID village, int n, String why) {
        if (!DutyBook.playerLed(village) || PlayerAway.stoodInFor(village, Civics.day(level))) return;   // [belong94]
        CompoundTag b = DutyBook.book(village);
        int now = b.getInt("neglect") + n;
        b.putInt("neglect", now);
        DutyBook.changed();
        Villages.Village v = Villages.get(village);
        if (v == null) return;
        long day = Civics.day(level);
        String due = Ledger.note(village, "civic.recall");
        if (now >= MayorDutyConfig.neglectRecall() && (due == null || due.isEmpty()) && (!b.contains("petitioned") || day - b.getLong("petitioned") >= 5)
                && Government.holdsElections(village)) {
            b.putLong("petitioned", day);
            Ledger.note(village, "civic.recall", Long.toString(day + 1));
            String name = PlayerLeader.leaderName(village);
            Villages.tell(village, day, "the town got up a petition to recall " + name + " for neglecting the office; the vote is tomorrow");
            Market.assemblyNews(village, "A petition to recall " + name + ": the desk's piled high and the chair's empty. The vote is tomorrow.");
            Troubles.sayOne(level, village, DutyLines.Kind.RECALL_PETITION, "");
            DutyBook.tell(level, village, Villages.name(village) + " has got up a petition to recall you for neglecting the office (" + why
                + "). The vote is tomorrow: do the job, quickly.", ChatFormatting.RED);
            DutyBook.record(level, village, "A petition to recall the " + DutyBook.title(village), "neglect: " + why, 0, "the town", null);
            DutyBook.away(level, village, "the town got up a petition to recall you");
        }
        if (now >= MayorDutyConfig.neglectNoConfidence() && Government.holdsElections(village) && CouncilChamber.folkMembers(village).size() >= 3
                && (!b.contains("noconf") || day - b.getLong("noconf") >= 5)) {
            b.putLong("noconf", day);
            String said = CouncilChamber.noConfidence(level, v, null);
            DutyBook.record(level, village, "The council moved no confidence", said, 0, "the council", null);
            DutyBook.tell(level, village, "The council of " + Villages.name(village) + " moved no confidence in you for neglect: " + said, ChatFormatting.RED);
            if (DutyBook.playerLed(village)) b.putInt("neglect", Math.max(0, now - 4));
        }
    }

    /** The job done: neglect worked off. */
    static void didSomething(ServerLevel level, UUID village, int n) {
        CompoundTag b = DutyBook.book(village);
        b.putInt("neglect", Math.max(0, b.getInt("neglect") - n));
        b.putInt("worked", b.getInt("worked") + n);
        DutyBook.changed();
    }

    static void solvedOne(UUID village) {
        CompoundTag b = DutyBook.book(village);
        b.putInt("solved", b.getInt("solved") + 1);
        UUID p = PlayerLeader.leaderId(village);
        if (p != null) Ledger.note(village, "duty.repute." + p, Integer.toString(Math.min(12, repute(village, p) + 2)));
    }

    static void stewardCount(UUID village) {
        CompoundTag b = DutyBook.book(village);
        b.putInt("stewarded", b.getInt("stewarded") + 1);
        DutyBook.changed();
    }

    /** The reputation a player carries into an election here for the job well done (PlayerLeader.record): up to twelve. */
    public static int repute(UUID village, UUID player) {
        return Math.max(0, Math.min(12, DutyBook.ledgerInt(village, "duty.repute." + player)));
    }

    /** Has the player who leads been seen in town on or since this day? */
    static boolean seenSince(UUID village, long day) {
        String s = Ledger.note(village, "civic.seen");
        try { return s != null && !s.isEmpty() && Long.parseLong(s) >= day; } catch (NumberFormatException e) { return false; }
    }

    /** Each morning: a great leader honoured; a neglectful one talked about. */
    static void weigh(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        CompoundTag b = DutyBook.book(id);
        int appr = PlayerLeader.approval(id);
        b.putInt("great", appr >= GREAT ? b.getInt("great") + 1 : 0);
        UUID p = PlayerLeader.leaderId(id);
        if (p != null && b.getInt("great") >= GREAT_DAYS && b.getInt("solved") >= 1 && !b.getBoolean("offered." + p)) {
            b.putBoolean("offered." + p, true);
            Ledger.note(id, "duty.repute." + p, Integer.toString(Math.min(12, repute(id, p) + 4)));
            Docket.post(level, id, Docket.Kind.STATUE, "statue", "The town would raise you a monument",
                "Five mornings at three quarters' approval and more, and the town's troubles seen to. The council offers a statue by the hall, or a plaque.", 4);
            Troubles.sayOne(level, id, DutyLines.Kind.PRAISE, "");
            DutyBook.record(level, id, "The town offered a monument", "a great " + DutyBook.title(id) + ", the council says", 0, "the council", null);
        }
        if (neglect(id) >= MayorDutyConfig.neglectRecall() / 2 && day % 2 == 0) Troubles.sayOne(level, id, DutyLines.Kind.NEGLECT, "");
        if (!seenSince(id, day - 1) && !PlayerAway.stoodInFor(id, day)) Troubles.sayOne(level, id, DutyLines.Kind.AWAY, "");
        DutyBook.changed();
    }

    /** Back after being away: told, and a folk says so; the desk keeps the box till the leader has read it. */
    static void welcomeBack(ServerLevel level, Villages.Village v, ServerPlayer p) {
        UUID id = v.id();
        ListTag away = DutyBook.list(id, "away");
        CompoundTag b = DutyBook.book(id);
        if (away.isEmpty() || b.getBoolean("toldAway")) return;
        b.putBoolean("toldAway", true);
        DutyBook.changed();
        p.sendSystemMessage(Component.literal("While you were away from " + Villages.name(id) + ": " + away.size() + (away.size() == 1 ? " thing" : " things")
            + " happened. Your desk's Today tab has the list.").withStyle(ChatFormatting.GOLD));
        for (VillageFolkEntity f : Elections.voters(id)) {
            if (f.isSleeping() || f.distanceToSqr(p) > 16 * 16) continue;
            DutyBook.say(level, f, DutyLines.Kind.WELCOME_BACK, id, "");
            break;
        }
    }

    /** The "while you were away" box, read: cleared. */
    static void noted(UUID village) {
        DutyBook.list(village, "away").clear();
        DutyBook.book(village).putBoolean("toldAway", false);
        DutyBook.changed();
    }

    // ------------------------------------------------------------------ hooks from elsewhere

    /** A building went up (Villages.noteProject). */
    public static void raised(UUID village, String structure, BlockPos at) {
        Docket.raised(village, structure, at);
    }

    /** A folk of the town died (Gatherings.mourn). */
    public static void died(UUID village, String name) {
        Docket.died(village, name);
    }

    /** A baby born (Church.born). */
    public static void born(VillageFolkEntity child) {
        Docket.born(child);
    }

    /** A monster put down near a town with bandits on its roads. */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof Enemy) || !(e.getEntity().level() instanceof ServerLevel level)) return;
        Villages.Village v = Villages.nearest(level, e.getEntity().blockPosition(), Villages.VILLAGE_RANGE);
        if (v != null && Troubles.of(v.id(), Troubles.Kind.BANDITS) != null) Troubles.killed(v.id());
    }

    // ------------------------------------------------------------------ the monument

    /**
     * The great leader's monument, of the town's own stone (Crafts.masonry: the stores' stone bricks or cobblestone, else bought
     * in from other towns) by the hall: a plinth of nine, a column of two and a plaque (a sign the town makes or has); or the
     * plaque alone on the hall's ground. Each block laid paid for (Mint.placed).
     */
    static String raiseStatue(ServerLevel level, Villages.Village v, boolean plaqueOnly) {
        UUID id = v.id();
        BlockPos hall = DutyBook.hall(id);
        BlockPos at = spot(level, v, hall, plaqueOnly ? 1 : 3);
        if (at == null) return "!There's no clear, level ground by the hall for it.";
        String name = PlayerLeader.leaderName(id);
        int laid = 0;
        if (!plaqueOnly) {
            List<BlockPos> cells = new ArrayList<>();
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) cells.add(at.offset(dx, 0, dz));
            cells.add(at.above());
            cells.add(at.above(2));
            int have = Market.stock(level, id, s -> s.is(Items.STONE_BRICKS) || s.is(Items.COBBLESTONE));
            if (have < cells.size()) TownImports.buy(level, v, Items.STONE_BRICKS, cells.size() - have, (cells.size() - have) / 2 + 1, 1, true);
            for (BlockPos c : cells) {
                Block b = Crafts.masonry(level, v);
                if (b == null) break;
                level.setBlockAndUpdate(c, b.defaultBlockState());
                Mint.placed("a leader's monument", true);
                laid++;
            }
            if (laid < cells.size()) return laid == 0 ? "!The stores have no stone for it, and none could be bought." : "The monument is begun (" + laid
                + " blocks); the rest waits on stone. The masons will finish it as it comes.";
        }
        BlockPos sign = plaqueOnly ? at : at.offset(0, 0, 2);
        if (!Petitions.clear(level, sign) && !plaqueOnly) sign = at.offset(2, 0, 0);
        if (Crafts.sign(level, v) && Petitions.clear(level, sign)) {
            Direction front = Direction.SOUTH;
            level.setBlock(sign, TownWood.local(level, v, Blocks.OAK_SIGN.defaultBlockState()).setValue(StandingSignBlock.ROTATION, RotationSegment.convertToSegment(front)), 3);
            Mint.placed("a leader's plaque", true);
            if (level.getBlockEntity(sign) instanceof SignBlockEntity s) {
                SignText face = new SignText();
                String[] lines = { MayorDesk.capital(DutyBook.title(id)), name, "who did the job", "day " + Civics.day(level) };
                for (int i = 0; i < 4; i++) face = face.setMessage(i, Component.literal(lines[i]));
                s.setText(face, true);
                s.setWaxed(true);
            }
        }
        Villages.tell(id, Civics.day(level), "the town raised " + (plaqueOnly ? "a plaque" : "a statue") + " to " + DutyBook.styled(id));
        DutyBook.feelAll(id, 1);
        UUID p = PlayerLeader.leaderId(id);
        if (p != null) Ledger.note(id, "duty.repute." + p, Integer.toString(Math.min(12, repute(id, p) + 2)));
        DutyBook.book(id).putLong("monument", at.asLong());
        return plaqueOnly ? "A plaque by the hall, of the town's own wood: your name, and that you did the job." : "A statue by the hall, of the town's own stone ("
            + laid + " blocks) and a plaque. Try not to look at it too often.";
    }

    @Nullable
    static BlockPos spot(ServerLevel level, Villages.Village v, BlockPos near, int size) {
        for (int r = 5; r <= 14; r += 3) {
            for (int a = 0; a < 8; a++) {
                int dx = (int) Math.round(Math.cos(a * Math.PI / 4) * r), dz = (int) Math.round(Math.sin(a * Math.PI / 4) * r);
                int x = near.getX() + dx, z = near.getZ() + dz;
                BlockPos top = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                boolean ok = true;
                for (int i = -size / 2; i <= size / 2 && ok; i++) for (int j = -size / 2; j <= size / 2 + (size > 1 ? 2 : 0) && ok; j++) {
                    BlockPos c = top.offset(i, 0, j);
                    ok = Petitions.clear(level, c) && level.getBlockState(c.above(2)).isAir()
                        && TownBlocks.mayPlace(level, v, c, TownBlocks.Why.CIVIC);
                }
                if (ok) return top;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ the board, the gossip, the talk

    /** The board's lines: the troubles (every town), and for a player who leads, the week's duties and the docket. */
    public static List<String> board(ServerLevel level, UUID village, long day) {
        List<String> out = new ArrayList<>(Troubles.board(village, day));
        if (!DutyBook.playerLed(village)) return out;
        int done = 0, missed = 0;
        for (String[] c : Duties.calendar(level, village)) {
            if (c[3].equals(Duties.DONE)) done++;
            else if (c[3].equals(Duties.MISSED)) missed++;
        }
        out.add((missed > done ? "RB|" : "RN|") + DutyBook.styled(village) + "'s week: " + done + " duties done, " + missed + " missed; "
            + Docket.open(village).size() + " on the desk.");
        return out;
    }

    /** Two folk on what the leader decided that touched one of them (only a party speaks of it, and only one who has dealt with it). */
    @Nullable
    public static String[] gossip(VillageFolkEntity a, VillageFolkEntity b) {
        UUID village = a.ownerId();
        if (village == null || !(a.level() instanceof ServerLevel level)) return null;
        UUID leader = PlayerLeader.leaderId(village);
        if (leader == null || !Witness.contact(a, leader)) return null;
        long day = Civics.day(level);
        ListTag r = DutyBook.list(village, "record");
        for (int i = r.size() - 1; i >= 0; i--) {
            CompoundTag e = r.getCompound(i);
            if (day - e.getLong("day") > 2) break;
            boolean party = false;
            for (Tag x : e.getList("parties", Tag.TAG_STRING)) if (x.getAsString().equals(a.getUUID().toString())) party = true;
            if (!party) continue;
            int d = e.getInt("d");
            String what = e.getString("what");
            String opener = (e.getString("by").equals("the steward") ? "The steward decided my business, not " + PlayerLeader.leaderName(village) + ". "
                : "I had my business before " + PlayerLeader.leaderName(village) + ". ") + (d >= 0 ? "Went my way, more or less." : "Didn't go my way.");
            String reply = DutyLines.say(level.getRandom(), d >= 0 ? DutyLines.Kind.REPLY_GOOD : DutyLines.Kind.REPLY_SOUR, PlayerLeader.leaderName(village),
                DutyBook.title(village), Villages.name(village), "");
            return new String[]{ opener, reply, what.length() > 0 ? "" : "" };
        }
        return null;
    }

    /** The talk menu: the docket, a folk's concern at surgery, the strikers' demand, a feud's side, an aide confronted. Null if not ours. */
    @Nullable
    public static String talk(VillageFolkEntity f, Player p, String t) {
        if (!(p instanceof ServerPlayer sp) || !(f.level() instanceof ServerLevel level) || f.ownerId() == null) return null;
        UUID village = f.ownerId();
        Villages.Village v = Villages.get(village);
        if (v == null) return null;
        boolean leads = PlayerLeader.leads(village, p.getUUID());
        if (has(t, "on my docket", "order of the day", "my docket", "what needs deciding")) {
            if (!leads) return "The docket's the " + DutyBook.title(village) + "'s. Lucky them.";
            PlayerLife.open(sp, "desk", LifePage.args("tab", "today"));
            int n = Docket.open(village).size();
            return n == 0 ? "Nothing on the desk this morning. Enjoy it; it won't last." : n + (n == 1 ? " thing" : " things") + " on the desk. The top one's been waiting.";
        }
        if (!has(t, "troubling you", "what do you want", "your side", "tell me your side", "explain yourself", "what's wrong", "whats wrong", "here for the surgery")) return null;
        if (!leads) return null;
        // At surgery: heard out.
        for (Tag x : Duties.queue(village)) {
            if (x instanceof CompoundTag q && q.getString("f").equals(f.getUUID().toString()) && !q.getBoolean("heard") && Duties.surgeryNow(level)) {
                String said = Duties.hear(level, sp, v, f.getUUID(), "listen");
                return said.startsWith("!") ? said.substring(1) : "It's " + q.getString("about") + ". Thank you for listening. Really.";
            }
        }
        for (CompoundTag tr : Troubles.open(village)) {
            Troubles.Kind k = Troubles.kind(tr);
            int id = tr.getInt("id");
            if (k == Troubles.Kind.STRIKE && Troubles.strikers(tr).contains(f.getUUID()) && !Troubles.step(tr, "hear")) {
                String said = Troubles.act(level, sp, v, id, "hear");
                return said.startsWith("!") ? said.substring(1) : "Fair pay. " + tr.getInt("demand") + " in the hundred. We'll be at the hall till then.";
            }
            if (k == Troubles.Kind.FEUD && (f.getUUID().toString().equals(tr.getString("a")) || f.getUUID().toString().equals(tr.getString("b")))) {
                String key = f.getUUID().toString().equals(tr.getString("a")) ? "hearA" : "hearB";
                if (!Troubles.step(tr, key)) {
                    String said = Troubles.act(level, sp, v, id, key);
                    return said.startsWith("!") ? said.substring(1) : "You want my side? Pull up a chair.";
                }
            }
            if (k == Troubles.Kind.SCANDAL && f.getUUID().toString().equals(tr.getString("a")) && Troubles.step(tr, "evidence") && !Troubles.step(tr, "confront")) {
                String said = Troubles.act(level, sp, v, id, "confront");
                return said.startsWith("!") ? said.substring(1) : "I can explain. Give me a minute to think of how.";
            }
        }
        return null;
    }

    static boolean has(String t, String... any) {
        for (String a : any) if (t.contains(a)) return true;
        return false;
    }

    // ------------------------------------------------------------------ tests and the staging

    /** Tests: a player put in office here outright (the elder, and PlayerLeader.take), as an election would. */
    public static void installForTests(ServerLevel level, Villages.Village v, ServerPlayer p) {
        long day = Civics.day(level);
        if (!Citizens.is(v.id(), p.getUUID())) Ledger.addCitizen(v.id(), p.getUUID(), p.getName().getString());
        Villages.electElder(v.id(), p.getUUID(), p.getName().getString(), day, null);
        PlayerLeader.take(level, v, p.getUUID(), p.getName().getString(), List.of(), day);
        Ledger.note(v.id(), "civic.seen", Long.toString(day));
    }

    /** Tests: the morning, as on this day (the docket, the duties, the troubles, the weighing). */
    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        morning(level, v, day);
    }

    /** Tests: the few-seconds round, now. */
    public static void roundForTests(ServerLevel level, Villages.Village v) {
        boolean was = standDown;
        standDown = false;
        try {
            UUID id = v.id();
            long keep = DutyBook.book(id).getLong("morning");
            DutyBook.book(id).putLong("morning", Civics.day(level) + 1);       // the round only, not the morning
            round(level, v);
            DutyBook.book(id).putLong("morning", keep);
        } finally {
            standDown = was;
        }
    }

    public static int neglectForTests(UUID village) {
        return neglect(village);
    }

    public static void neglectForTests(ServerLevel level, UUID village, int n) {
        neglect(level, village, n, "a test");
    }

    public static List<String> saidForTests() {
        return new ArrayList<>(DutyBook.SAID);
    }

    /** Tests: the record, newest last: "what -> landed (by, delta)". */
    public static List<String> recordForTests(UUID village) {
        List<String> out = new ArrayList<>();
        for (Tag x : DutyBook.list(village, "record")) if (x instanceof CompoundTag c) out.add(c.getString("what") + " -> " + c.getString("landed") + " (" + c.getString("by") + ", " + c.getInt("d") + ")");
        return out;
    }

    /** Tests: the approval trend's reasons, newest last: "+6 handled the strike well". */
    public static List<String> trendForTests(UUID village) {
        List<String> out = new ArrayList<>();
        for (Tag x : DutyBook.list(village, "trend")) if (x instanceof CompoundTag c) out.add((c.getInt("d") > 0 ? "+" : "") + c.getInt("d") + " " + c.getString("why"));
        return out;
    }

    public static List<String> awayForTests(UUID village) {
        List<String> out = new ArrayList<>();
        for (Tag x : DutyBook.list(village, "away")) out.add(x.getAsString());
        return out;
    }

    /** Tests: the docket's open items, "KIND id title". */
    public static List<String> docketForTests(UUID village) {
        List<String> out = new ArrayList<>();
        for (CompoundTag c : Docket.open(village)) out.add(c.getString("kind") + " " + c.getInt("id") + " " + c.getString("title"));
        return out;
    }

    public static int docketIdForTests(UUID village, Docket.Kind k) {
        for (CompoundTag c : Docket.open(village)) if (Docket.kind(c) == k) return c.getInt("id");
        return -1;
    }

    /** Tests: a docket item as written (a copy), or an empty tag. */
    public static CompoundTag docketTagForTests(UUID village, int id) {
        CompoundTag c = Docket.byId(village, id);
        return c == null ? new CompoundTag() : c.copy();
    }

    /** Tests: an item's due day moved (to see it lapse). */
    public static void docketDueForTests(UUID village, int id, long due, long posted) {
        CompoundTag c = Docket.byId(village, id);
        if (c != null) { c.putLong("due", due); c.putLong("day", posted); }
    }

    /** Tests: a building finished, as Villages.noteProject would tell it. */
    public static void raisedForTests(UUID village, String structure, BlockPos at) {
        raised(village, structure, at);
    }

    /** Tests: a petition got up by this folk for this kind of thing at this spot, as Petitions.raiseFor writes one. Its number. */
    /** Tests: the town's petitions cleared, so the one a test raises is the one on the desk. */
    public static void clearPetitionsForTests(UUID village) {
        Petitions.all(village).clear();
    }

    public static int petitionForTests(ServerLevel level, Villages.Village v, VillageFolkEntity f, BlockPos at, String kind) {
        Petitions.Kind k = Petitions.Kind.valueOf(kind);
        CompoundTag c = new CompoundTag();
        c.putInt("n", Civics.nextId());
        c.putString("kind", k.name());
        c.putString("by", f.getUUID().toString());
        c.putString("byName", f.displayNameCap());
        c.putLong("at", at.asLong());
        c.putString("words", k.words + " by the square");
        c.putLong("raised", Civics.day(level));
        c.putString("state", Petitions.OPEN);
        c.put("names", new ListTag());
        Petitions.all(v.id()).add(c);
        Petitions.sign(c, f);
        Civics.changed();
        return c.getInt("n");
    }

    /** Tests: a fire's damage as the brigade finds it: a building on the register here, and these places of it burnt (air now). */
    public static int fireForTests(ServerLevel level, Villages.Village v, BlockPos anchor, List<BlockPos> burnt) {
        Ledger.built(v.id(), "house", anchor, Direction.NORTH);
        java.util.Map<Long, net.minecraft.world.level.block.state.BlockState> cells = new java.util.LinkedHashMap<>();
        for (BlockPos b : burnt) {
            level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
            cells.put(b.asLong(), Blocks.OAK_PLANKS.defaultBlockState());
        }
        java.util.Map<Long, java.util.Map<Long, net.minecraft.world.level.block.state.BlockState>> stood = new java.util.HashMap<>();
        stood.put(anchor.asLong(), cells);
        return Rebuilding.afterFire(level, v, stood, "a house", "a test's spark");
    }

    /** Tests: a clear spot near the town's heart where a street light may go (the gate allowing). */
    @Nullable
    public static BlockPos lampSpotForTests(ServerLevel level, Villages.Village v) {
        for (int r = 6; r <= 20; r += 2) for (int a = 0; a < 12; a++) {
            int x = v.centre().getX() + (int) Math.round(Math.cos(a * Math.PI / 6) * r), z = v.centre().getZ() + (int) Math.round(Math.sin(a * Math.PI / 6) * r);
            BlockPos top = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (Petitions.clear(level, top) && level.getBlockState(top.above(2)).canBeReplaced()
                && TownBlocks.allows(level, v, top, TownBlocks.Why.LAMP) && TownBlocks.allows(level, v, top.above(), TownBlocks.Why.LAMP)) return top;
        }
        return null;
    }

    public static boolean triggerRealForTests(ServerLevel level, Villages.Village v, Troubles.Kind k) {
        return Troubles.trigger(level, v, k, Civics.day(level), false);
    }

    public static String duty(ServerLevel level, UUID village, Duties.Duty d) {
        return Duties.state(village, Duties.week(Civics.day(level)), d);
    }
}
