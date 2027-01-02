package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.net.EarnPayload;
import com.jrpetty.mcassistant.village.EarnMath;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.ServiceHours;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [earning] Paid shifts: a player takes a job in a town for a few hours (or as a standing job, every day at its hours),
 * does real tasks with the town's own mechanics (ShiftTasks: serving at the counter, waiting tables, cooking tickets,
 * harvesting and replanting, hauling, smelting, walking the night watch's round, laying a building's missing blocks),
 * and is paid for each task the moment it is done.
 * <ul>
 * <li><b>Getting a job.</b> Open shifts ({@link #offers}) show on the Earnings page, at the workplace's counter (its
 *     Work tab) and from the boss in talk: the role, its hours, the pay a task and a day, and what it needs. One click
 *     takes it, once or standing; {@link #quit} at any time.</li>
 * <li><b>Clear while working.</b> The shift HUD (client/ShiftHud) shows the role, the task in plain words, a marker on
 *     its target, the tasks done and pay this shift, the time left and the rating; the first time a role is taken its
 *     "how this job works" card.</li>
 * <li><b>Good or bad.</b> Each task is rated one to five stars against what matters for it (EarnMath.stars: speed
 *     against par, mistakes, quality), shown with its reason ("★★★★ served in 8s, par 12s"). A job skill per role
 *     (Novice to Master, with experience) adds a tenth to pay a level, raises tips, opens the senior post (head cook,
 *     foreman: a quarter more) and the folk think the better of a good hand. Poor shifts in a row bring a warning, then
 *     the loss of a standing job, with the reason.</li>
 * <li><b>Paid at once.</b> A task's pay comes out of the treasury (the town's wage budget for players, a day's worth a
 *     role: {@link #budget}) into the pack ("+3 coin from Harbour for serving Ada"), tips out of the customer's own
 *     purse. A town that cannot pay does not offer the job ("unpaid"). The end of the shift sums it up.</li>
 * </ul>
 * <b>Cost.</b> Nothing ticks without a shift on: once a second for each player on one (its task looked at, a new one
 * found when it has none), and the HUD sent only when it changed.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Shifts {

    private Shifts() {}

    /** A shift's length (ticks: four hours of the day), and how long a player may be away from the job before it ends. */
    static final long LENGTH = 4000L, AWAY = 600L;
    /** How far from the workplace counts as away (blocks over the town's reach for the roaming jobs). */
    static final int NEAR_POST = 48, ROAM = 32;
    /** A task not finished in so many times its par is given up (no pay, one star). */
    static final int GIVE_UP_PARS = 4;
    /** The tasks a day a town budgets its player wages for, a role; the wage level's least and most. */
    static final int BUDGET_TASKS = 40;
    static final double PAY_LEAST = 0.6, PAY_MOST = 1.6, STANDARD_WAGE = 5.0;
    /** Days a player let go from a standing job waits before taking that job standing again. */
    static final int LET_GO_DAYS = 3;
    /** The tag on a thing a shift has put in the player's hands (a plate on its way to a table). */
    static final String MARK = "mca_shift";

    // ------------------------------------------------------------------ a shift and its task

    /** One task: what, where, since when, against what par, and how it is going. */
    static final class Task {
        final String kind;
        String text;
        @Nullable BlockPos target;
        int entity = -1;
        final List<BlockPos> marks = new ArrayList<>();
        final long started;
        long par;
        int mistakes, leg;
        // What it is about (each role uses its own).
        int order = -1, line = -1, table = -1, count, deposit, laid;
        /** [worth93] What the goods lent for it are worth (its deposit may be less: WorkWorth.deposit). */
        int worth;
        /** When a farm hand broke the plot (the replanting's clock starts). */
        long since;
        long placeAnchor, readyAt, burnAt;
        @Nullable UUID folk;
        @Nullable BlockPos to;
        @Nullable net.minecraft.world.item.Item item;
        String who = "";
        /** A builder's hand's cells of the drawing, in step with its marks, and the building's facing. */
        final List<com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement> plan = new ArrayList<>();
        @Nullable net.minecraft.core.Direction facing;

        Task(String kind, String text, @Nullable BlockPos target, long started, long par) {
            this.kind = kind;
            this.text = text;
            this.target = target;
            this.started = started;
            this.par = Math.max(20, par);
        }
    }

    /** A player's shift: where, what as, until when, and how it has gone. */
    static final class Shift {
        final UUID player;
        final UUID village;
        final ShiftRole role;
        final boolean standing, senior;
        @Nullable final ServiceRole served;
        final BlockPos post;
        final long started, ends;
        final int level0, xp0;
        @Nullable Task task;
        int tasks, starTotal, pay, tips, xp, failed;
        double carry;
        long awaySince = -1, idleSince, lastFind;
        String last = "";
        int lastStars;
        long lastAt;
        boolean howTo;
        int lastPrint;
        long lastSent;
        int round;
        /** [wpb] Output this shift in the job card's units (plots, ingots, fish, blocks...), the ticks there was no work to
         *  be had (the boss excuses it), and the trade it is worked for (a workshop's recipe). */
        double units;
        long noWork;
        String trade = "";
        /** [worth93] What came of it (WorkWorth); how long with nothing to do on end; whether it was cut short through no
         *  fault of the player's (no work left, the wages spent, the bell, logging off): the hours it lost ask nothing. */
        final WorkWorth.Tally tally = new WorkWorth.Tally();
        long dry;
        boolean cutShort, spent;
        /** [work97] The work it is lent to while there is none of its own (ShiftTasks.lend), the tasks of others' work done,
         *  and until when it has to be back at its own post. */
        @Nullable ShiftRole lent;
        int lentDone;
        long backBy;

        /** [work97] The work in hand: its own, or what it is lent to. */
        ShiftRole at() {
            return lent != null ? lent : role;
        }

        Shift(UUID player, UUID village, ShiftRole role, boolean standing, boolean senior, @Nullable ServiceRole served, BlockPos post,
              long started, long ends, int xp0) {
            this.player = player;
            this.village = village;
            this.role = role;
            this.standing = standing;
            this.senior = senior;
            this.served = served;
            this.post = post;
            this.started = started;
            this.ends = ends;
            this.xp0 = xp0;
            this.level0 = EarnMath.level(xp0);
            this.idleSince = started;
        }

        String title() {
            return senior ? role.senior : role.title;
        }
    }

    static final Map<UUID, Shift> ON = new ConcurrentHashMap<>();

    public static void resetForTests() {
        ON.clear();
        ShiftTasks.resetForTests();
    }

    @Nullable
    static Shift of(Player p) {
        return ON.get(p.getUUID());
    }

    /** Is this player on a shift now? */
    public static boolean onShift(Player p) {
        return ON.containsKey(p.getUUID());
    }

    /** Is this something a shift put in the player's hands (not the player's own to sell)? */
    public static boolean isShiftItem(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().contains(MARK);
    }

    // ------------------------------------------------------------------ the job skill and the standing job

    static CompoundTag skills(Player p) {
        CompoundTag root = Earnings.data(p);
        if (!root.contains("skills")) root.put("skills", new CompoundTag());
        return root.getCompound("skills");
    }

    /** The player's experience at a job. */
    public static int xp(Player p, ShiftRole r) {
        return skills(p).getInt(r.id);
    }

    public static int level(Player p, ShiftRole r) {
        return EarnMath.level(xp(p, r));
    }

    /** The player's standing job: {town, role id}, or null. */
    @Nullable
    static String[] standing(Player p) {
        CompoundTag root = Earnings.data(p);
        if (!root.contains("standing")) return null;
        CompoundTag s = root.getCompound("standing");
        return new String[]{ s.getString("town"), s.getString("role") };
    }

    private static void setStanding(Player p, @Nullable UUID town, @Nullable ShiftRole r) {
        CompoundTag root = Earnings.data(p);
        if (town == null || r == null) { root.remove("standing"); return; }
        CompoundTag s = new CompoundTag();
        s.putString("town", town.toString());
        s.putString("role", r.id);
        root.put("standing", s);
    }

    /** A short record of the player's shifts (the page and the journal): the last few, newest first. */
    static List<String> history(Player p) {
        ListTag l = Earnings.data(p).getList("shifts", 8);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
        return out;
    }

    private static void remember(Player p, String line) {
        CompoundTag root = Earnings.data(p);
        ListTag l = root.getList("shifts", 8);
        l.add(0, StringTag.valueOf(line));
        while (l.size() > 8) l.remove(l.size() - 1);
        root.put("shifts", l);
    }

    // ------------------------------------------------------------------ offers

    /** An open shift: what, where, the hours, the pay a task and a day, what it needs; why not when it cannot be. */
    public record Offer(ShiftRole role, String title, UUID village, BlockPos post, String hours, double perTask, int perDay,
                        String needs, String whyNot, boolean senior) {}

    /** The town's wage level for its players' shifts: its folk's average wage against the usual, within bounds. */
    static double payLevel(UUID village) {
        int n = 0, sum = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a.isBaby()) continue;
            n++;
            sum += Market.wage(a);
            if (n >= 40) break;
        }
        double avg = n == 0 ? STANDARD_WAGE : sum / (double) n;
        return Math.max(PAY_LEAST, Math.min(PAY_MOST, avg / STANDARD_WAGE));
    }

    /** What the town budgets a day for players' work in a role (in coin). */
    static int budget(UUID village, ShiftRole r) {
        return (int) Math.round(r.wage * payLevel(village) * BUDGET_TASKS);
    }

    static String payer(ShiftRole r) {
        return "shift/" + r.id;
    }

    /** The shifts this town has open now for this player: the workplace found, the hours, the pay, or why not. */
    public static List<Offer> offers(ServerLevel level, Villages.Village v, @Nullable Player p) {
        List<Offer> out = new ArrayList<>();
        double payLevel = payLevel(v.id());
        for (ShiftRole r : ShiftRole.values()) {
            Offer o = offer(level, v, p, r, payLevel);
            if (o != null) out.add(o);
        }
        return out;
    }

    /** One job's offer in this town (null if the town has nowhere to work it). */
    @Nullable
    static Offer offer(ServerLevel level, Villages.Village v, @Nullable Player p, ShiftRole r, double payLevel) {
        long time = level.getDayTime() % 24000L, day = level.getDayTime() / 24000L;
        ShiftTasks.Post post = ShiftTasks.postFor(level, v, r, p);          // [worth93] its own employer's counter, for a hand with a job
        if (post == null) return null;
        ServiceHours hours = r.hours(post.served());
        int lv = p == null ? 0 : level(p, r);
        boolean senior = lv >= EarnMath.SENIOR_LEVEL;
        double perTask = EarnMath.taskPay(r.wageIn(v.id()) * payLevel, 4, lv, senior);   // [wpb] the harvest rate in its week
        int left = budget(v.id(), r) - Earnings.spentToday(v.id(), payer(r), day);
        String why = "";
        boolean hired = p != null && WorkLife.employee(p, v.id(), r);       // [worth93] a job's wage is its employer's to find, not the day-work budget's
        if (!hired && Ledger.coins(v.id()) < Math.max(3, Math.ceil(perTask * 3))) why = "Unpaid: the treasury can't pay wages just now.";
        else if (!hired && left < Math.ceil(perTask)) why = "The day's wages for this job are spent. Come back tomorrow.";
        else if (!hours.isOpen(time)) why = hours.nextOpening(time) + ".";
        else if (!post.ready()) why = post.why();
        return new Offer(r, senior ? r.senior : r.title, v.id(), post.pos(), hours.words(), perTask, (int) Math.round(perTask * 12), r.needs, why, senior);
    }

    // ------------------------------------------------------------------ taking and quitting

    /** Take a shift (once, or standing: every day at its hours). What it says. */
    public static String take(ServerPlayer p, @Nullable UUID town, String roleId, boolean standing) {
        if (!(p.level() instanceof ServerLevel level)) return "";
        ShiftRole r = ShiftRole.of(roleId);
        Villages.Village v = town == null ? PlayerServices.townAt(level, p.blockPosition()) : Villages.get(town);
        if (r == null || v == null) return "There's no such job here.";
        if (ON.containsKey(p.getUUID())) return "You're on a shift already: finish it or quit first.";
        long day = level.getDayTime() / 24000L;
        if (Laws.banished(v.id(), p.getUUID(), day) || Standing.of(v.id(), p.getUUID(), level.getGameTime()).title() == Standing.Title.OUTCAST) {
            return "Nobody in " + Villages.name(v.id()) + " will give you work.";
        }
        if (standing) {
            CompoundTag root = Earnings.data(p);
            if (root.contains("letgo/" + r.id) && day - root.getLong("letgo/" + r.id) < LET_GO_DAYS) return "You were let go from that job lately. Take it shift by shift for now.";
        }
        Offer o = offer(level, v, p, r, payLevel(v.id()));
        if (o == null && standing && WorkLife.employee(p, v.id(), r)) {     // [worth93] a hand taken on is on the books, work today or not: its day never began again
            setStanding(p, v.id(), r);
            Earnings.data(p).putLong("standingDay", -1);
            return "There's nothing for you to do yet: it needs " + r.needs + ". You'll be told when there is.";
        }
        if (o == null) return Villages.name(v.id()) + " has no " + r.title.toLowerCase(Locale.ROOT) + " work: it needs " + r.needs + ".";
        if (standing) {
            setStanding(p, v.id(), r);
            Earnings.data(p).putLong("standingDay", -1);
        }
        if (!o.whyNot().isEmpty()) {
            return standing ? "Your standing job as " + o.title().toLowerCase(Locale.ROOT) + " in " + Villages.name(v.id()) + " is yours. "
                + o.whyNot() + " Your shift starts then." : "Not now: " + o.whyNot();
        }
        if (standing && Math.sqrt(p.blockPosition().distSqr(o.post())) > NEAR_POST) {   // [worth93] a day's job starts at its post
            return "Your day as " + o.title().toLowerCase(Locale.ROOT) + " starts when you get to " + r.place + ".";
        }
        start(level, p, v, r, standing, o);
        return "";
    }

    private static void start(ServerLevel level, ServerPlayer p, Villages.Village v, ShiftRole r, boolean standing, Offer o) {
        ShiftTasks.Post post = ShiftTasks.postFor(level, v, r, p);
        if (post == null) return;
        long now = level.getGameTime();
        long time = level.getDayTime() % 24000L;
        ServiceHours hours = r.hours(post.served());
        long toClose = hours.open() == hours.close() ? LENGTH : Math.floorMod(hours.close() - time, 24000L);
        Shift s = new Shift(p.getUUID(), v.id(), r, standing, o.senior(), post.served(), post.pos(), now, now + Math.min(LENGTH, toClose),
            xp(p, r));
        CompoundTag root = Earnings.data(p);
        s.howTo = !root.getBoolean("seen/" + r.id);
        root.putBoolean("seen/" + r.id, true);
        if (standing) root.putLong("standingDay", level.getDayTime() / 24000L);
        s.trade = PlayerJobs.tradeOf(p, r);                                 // [wpb] the workshop's recipe follows the job's trade
        ON.put(p.getUUID(), s);
        WorkLife.shiftStarted(level, p, s);                                 // [wpb] the toast, the arrow, the day's target
        p.sendSystemMessage(Component.literal("Shift started: " + s.title() + " at " + Villages.name(v.id()) + " (" + r.place + "), till "
            + ServiceHours.clock((int) ((time + (s.ends - now)) % 24000L)) + ". " + (WorkLife.employee(p, v.id(), r) ? WorkLife.payLine(p) + "."
            : "About " + String.format(Locale.ROOT, "%.1f", o.perTask()) + " coin a task.")).withStyle(ChatFormatting.GREEN));
        if (s.howTo) for (String line : r.howTo) p.sendSystemMessage(Component.literal("  • " + line).withStyle(ChatFormatting.GRAY));
        if (s.howTo) p.sendSystemMessage(Component.literal("  • To stop early: the Jobs page, Clock off. You're paid for what you did.").withStyle(ChatFormatting.GRAY));   // [worth93]
        level.playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.6F, 1.2F);
        hud(p, s, true);
    }

    /** Quit the shift now (paid for what was done), and the standing job too if asked. What it says. */
    public static String quit(ServerPlayer p, boolean standing) {
        Shift s = ON.get(p.getUUID());
        String said = "";
        if (standing && standing(p) != null) {
            setStanding(p, null, null);
            said = "You've given up your standing job. ";
        }
        if (s != null && p.level() instanceof ServerLevel level) {
            end(level, p, s, "You clocked off.");
            return said;
        }
        return said.isEmpty() ? "You're not on a shift." : said.trim();
    }

    // ------------------------------------------------------------------ a task done

    /**
     * A task finished: rated (EarnMath.stars against its par, its mistakes and the quality lost), paid at once out of
     * the treasury in coin (whole coins; the hundredths carried to the next task), the skill's experience, the folk
     * served the happier (or not), a tip from its purse for fine work. {@code units}: how many it was worth (ingots
     * smelted, blocks laid).
     */
    static void done(ServerLevel level, ServerPlayer p, Shift s, Task t, int qualityLost, double units, String what,
                     @Nullable VillageFolkEntity customer) {
        long took = level.getGameTime() - t.started;
        int stars = EarnMath.stars(t.par, took, t.mistakes, qualityLost);
        ShiftRole as = s.at();                                              // [work97] paid, and learnt, as what was done
        int lv = EarnMath.level(xp(p, as));
        double owed = EarnMath.taskPay(as.wageIn(s.village) * payLevel(s.village), stars, lv, s.senior && s.lent == null) * Math.max(0, units) + s.carry;   // [wpb]
        int coins = (int) Math.floor(owed + 1e-9);
        long day = level.getDayTime() / 24000L;
        int left = budget(s.village, as) - Earnings.spentToday(s.village, payer(as), day);
        int asked = coins;
        coins = Math.max(0, Math.min(coins, left));
        boolean onTheBooks = PlayerJobs.onTheBooks(p, s.role, stars);
        if (onTheBooks) { coins = 0; owed = 0; }                            // [player15] a job's task: its wage on payday is the pay
        int paid = coins <= 0 ? 0 : Earnings.fromTreasury(p, s.village, coins, Earnings.Source.SHIFT, Villages.name(s.village),
            "for " + what + " (" + EarnMath.starWord(stars) + ")");
        Earnings.spend(s.village, payer(as), day, paid);
        s.carry = Math.max(0, owed - paid);
        if (s.carry > 3) s.carry = 0;                                       // what the budget could not pay is not owed
        if (!onTheBooks && asked > 0 && paid < asked && s.lent == null) s.spent = true;       // [worth93] the day's wages for it are gone: said, and the shift ended (second)
        s.pay += paid;
        s.tasks++;
        s.starTotal += stars;
        if (s.lent == null) s.units += Math.max(0, units);                  // [wpb] toward the job card's target
        else s.lentDone++;                                                  // [work97] a task of the day's, not a unit of its own trade
        WorkWorth.did(s, t, units, customer);                               // [worth93] who it was for, where it went
        WorkLife.taskDone(level, p, s, t, stars, s.lent == null ? units : 0, what);              // [wpb] the boss's tally and commission
        int gain = EarnMath.xpFor(stars);
        skills(p).putInt(as.id, xp(p, as) + gain);
        if (s.lent == null) s.xp += gain;
        int lv1 = EarnMath.level(xp(p, as));
        if (lv1 > lv) {
            p.sendSystemMessage(Component.literal("Your skill as " + as.title.toLowerCase(Locale.ROOT) + " is now " + EarnMath.LEVELS[lv1]
                + ": a tenth more pay" + (lv1 >= EarnMath.SENIOR_LEVEL ? ", and the post of " + as.senior.toLowerCase(Locale.ROOT) + " is open to you." : ".")).withStyle(ChatFormatting.AQUA));
        }
        s.last = EarnMath.starWord(stars) + " — " + reason(t, took, qualityLost);
        s.lastStars = stars;
        s.lastAt = level.getGameTime();
        if (customer != null) {
            if (stars >= 5) customer.persona().feelFor(p.getUUID(), p.getName().getString(), 1);
            if (stars <= 1) {
                customer.persona().feelFor(p.getUUID(), p.getName().getString(), -1);
                FolkTalk.speak(customer, FolkTalk.pick(customer.getRandom(), "That took an age.", "I'll be having a word with the boss.",
                    "Not the service I'm used to."));
            }
            int chance = EarnMath.tipChance(stars, lv1);
            if (chance > 0 && level.getRandom().nextInt(100) < chance) {
                int tip = stars >= 5 && level.getRandom().nextBoolean() ? 2 : 1;
                if (customer.spend(tip)) {
                    Earnings.giveCoins(p, tip);
                    CoinCensus.playerOut(CoinCensus.purseTown(customer), tip, p, PlayerFinance.Cat.TIPS, "a tip");   // [health]
                    Earnings.record(p, s.village, Earnings.Source.TIPS, tip, customer.displayNameCap(), "as a tip");
                    s.tips += tip;
                }
            }
        }
        level.playSound(null, p.blockPosition(), stars >= 4 ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.NOTE_BLOCK_BASS.value(),
            SoundSource.PLAYERS, 0.5F, stars >= 4 ? 1.4F : 0.8F);
        s.task = null;
        s.idleSince = level.getGameTime();
        hud(p, s, true);
    }

    /** A task given up or spoilt: one star counted, nothing paid, the reason said. */
    static void failed(ServerLevel level, ServerPlayer p, Shift s, String why) {
        s.tasks++;
        s.starTotal += 1;
        s.failed++;
        s.last = EarnMath.starWord(1) + " — " + why;
        s.lastStars = 1;
        s.lastAt = level.getGameTime();
        s.task = null;
        s.idleSince = level.getGameTime();
        p.sendSystemMessage(Component.literal(why).withStyle(ChatFormatting.RED));
        hud(p, s, true);
    }

    /** "served in 8s, par 12s", and the mistakes and quality, in words. */
    private static String reason(Task t, long took, int qualityLost) {
        StringBuilder sb = new StringBuilder(t.kind).append(" in ").append(secs(took)).append(", par ").append(secs(t.par));
        if (t.mistakes > 0) sb.append("; ").append(t.mistakes).append(t.mistakes == 1 ? " mistake" : " mistakes");
        if (qualityLost > 0) sb.append("; ").append(qualityLost >= 2 ? "poor finish" : "could be better");
        return sb.toString();
    }

    static String secs(long ticks) {
        return Math.max(0, Math.round(ticks / 20.0)) + "s";
    }

    // ------------------------------------------------------------------ the end of a shift

    /** The shift over: summed up (tasks, stars, pay, tips, the skill gained), a standing job's record kept. */
    static void end(ServerLevel level, ServerPlayer p, Shift s, String why) {
        ON.remove(p.getUUID());
        List<String> did = List.of();                                       // [worth93] what came of it, in plain figures
        try {
            did = WorkWorth.lines(level, p, s);
        } catch (RuntimeException e) {
            if (LOGGED.add("worth")) com.mojang.logging.LogUtils.getLogger().warn("[worth93] a shift's worth could not be told", e);
        }
        WorkLife.shiftEnded(level, p, s, why);                              // [wpb] the day's output against the card, for the boss
        if (s.task != null) ShiftTasks.release(level, p, s, s.task);
        s.task = null;
        double avg = s.tasks == 0 ? 0 : s.starTotal / (double) s.tasks;
        boolean nothingToDo = s.tasks == 0 && (s.cutShort || s.noWork >= 400 && s.noWork * 2 >= level.getGameTime() - s.started);
        boolean poor = !nothingToDo && EarnMath.poorShift(s.tasks, s.starTotal);   // [worth93] a shift with no work in it is nobody's poor shift
        CompoundTag root = Earnings.data(p);
        root.remove("held");                                                // [worth93] the task's deposit, settled below
        String streakKey = "poor/" + s.role.id;
        int streak = poor ? root.getInt(streakKey) + 1 : nothingToDo ? root.getInt(streakKey) : 0;
        root.putInt(streakKey, streak);
        String verdict = "";
        String[] job = standing(p);
        boolean standingHere = job != null && job[0].equals(s.village.toString()) && job[1].equals(s.role.id);
        if (poor && standingHere && !PlayerJobs.employed(p)) {             // [wpb] a job's boss judges the week, not the shift (WorkLife)
            if (streak >= EarnMath.LET_GO_AFTER) {
                setStanding(p, null, null);
                root.putLong("letgo/" + s.role.id, level.getDayTime() / 24000L);
                verdict = "You've been let go from your standing job: " + streak + " poor shifts in a row (under "
                    + EarnMath.POOR_TENTHS / 10.0 + " stars, or nothing done).";
            } else if (streak >= EarnMath.WARN_AFTER) {
                verdict = "A warning from the boss: " + streak + " poor shifts in a row. One more and the job goes to somebody else.";
            }
        }
        String payWords = WorkLife.payWords(p, s);                          // [worth93] "wage 8c, paid tomorrow morning" on a job; the coin paid otherwise
        String summary = String.format(Locale.ROOT, "%s at %s: %d %s, %s stars, %s, %d in tips, +%d skill (%s).",
            s.title(), Villages.name(s.village), s.tasks, s.tasks == 1 ? "task" : "tasks", s.tasks == 0 ? "no" : String.format(Locale.ROOT, "%.1f", avg),
            payWords.isEmpty() ? s.pay + " coin pay" : payWords, s.tips, s.xp, EarnMath.LEVELS[level(p, s.role)]);
        remember(p, "Day " + level.getDayTime() / 24000L + ": " + summary);
        p.sendSystemMessage(Component.literal("Shift over. " + why + " " + summary).withStyle(ChatFormatting.GREEN));
        for (String line : did) p.sendSystemMessage(Component.literal("  " + line).withStyle(ChatFormatting.GRAY));   // [worth93]
        if (!verdict.isEmpty()) p.sendSystemMessage(Component.literal(verdict).withStyle(ChatFormatting.RED));
        if (WorkWorth.good(s) > 0) Villages.tell(s.village, level.getDayTime() / 24000L, p.getName().getString() + " worked a shift as "
            + s.title().toLowerCase(Locale.ROOT) + (s.pay > 0 ? ", paid " + s.pay + " coin" : ""));
        String mark = "";
        try {
            mark = WorkWorth.notice(level, p, s, avg);                      // [worth93] the boss and those about, and the town's own record of it
        } catch (RuntimeException e) {
            if (LOGGED.add("notice")) com.mojang.logging.LogUtils.getLogger().warn("[worth93] a shift could not be noticed", e);
        }
        if (!mark.isEmpty()) p.sendSystemMessage(Component.literal(mark).withStyle(ChatFormatting.AQUA));
        CompoundTag t = hudTag(level, p, s);
        t.putBoolean("active", false);
        CompoundTag sum = new CompoundTag();
        sum.putString("title", s.title() + " — shift over");
        sum.putString("why", why);
        sum.putInt("tasks", s.tasks);
        sum.putInt("starsX10", (int) Math.round(avg * 10));
        sum.putInt("pay", s.pay);
        sum.putString("payWords", payWords);
        ListTag dl = new ListTag();
        for (String line : did) dl.add(StringTag.valueOf(line));
        sum.put("did", dl);
        sum.putInt("tips", s.tips);
        sum.putInt("xp", s.xp);
        sum.putString("level", EarnMath.LEVELS[level(p, s.role)]);
        sum.putFloat("progress", (float) EarnMath.levelProgress(xp(p, s.role)));
        sum.putString("verdict", verdict);
        t.put("summary", sum);
        LAST_HUD.put(p.getUUID(), t);
        Earnings.send(p, EarnPayload.HUD, t);
    }

    // ------------------------------------------------------------------ the second

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 7) return;
        try {
            for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) {
                if (!(p.level() instanceof ServerLevel level)) continue;
                Shift s = ON.get(p.getUUID());
                if (s != null) second(level, p, s);
                else if (Earnings.data(p).contains("standing")) standingDue(level, p);
            }
            // A player gone from the server: its shift ends with it (its task's goods put back).
            for (UUID id : List.copyOf(ON.keySet())) {
                if (event.getServer().getPlayerList().getPlayer(id) == null) {
                    Shift s = ON.remove(id);
                    if (s != null && s.task != null) ShiftTasks.releaseOffline(event.getServer().overworld(), s, s.task);
                }
            }
        } catch (RuntimeException e) {
            if (LOGGED.add("tick")) com.mojang.logging.LogUtils.getLogger().warn("[earning] a shift's second failed", e);
        }
    }

    private static final java.util.Set<String> LOGGED = ConcurrentHashMap.newKeySet();

    /** A second of a shift: over? away? the task given up? a new one found? the HUD brought up to date. */
    static void second(ServerLevel level, ServerPlayer p, Shift s) {
        long now = level.getGameTime();
        Villages.Village v = Villages.get(s.village);
        if (!p.isAlive()) s.cutShort = true;
        if (v == null || !p.isAlive()) { end(level, p, s, v == null ? "The town is gone." : "You were knocked out."); return; }   // [wpb] the right reason
        if (now >= s.ends) { end(level, p, s, "The shift's hours are up."); return; }
        if (Raids.underAlarm(s.village) && s.role != ShiftRole.WATCH) { s.cutShort = true; end(level, p, s, "The bell rang: everybody to safety."); return; }
        if (s.spent && s.task == null) {                                    // [worth93] said, where a task's pay used to come to nothing without a word
            s.cutShort = true;
            end(level, p, s, "The town's wages for this work are spent for today: you're free to go. There'll be more tomorrow.");
            return;
        }
        boolean roams = s.lent != null || s.role == ShiftRole.HAUL || s.role == ShiftRole.SMELT || s.role == ShiftRole.FARM || s.role == ShiftRole.WATCH
            || s.role == ShiftRole.HEALER                                    // [roles-a] the laid-up at home as well as the ward
            || s.role == ShiftRole.WOOD || s.role == ShiftRole.SHEAR         // [roles-d] the woods and the pen, out at the edge
            || s.role == ShiftRole.MINE || s.role == ShiftRole.FISH || s.role == ShiftRole.CRAFT;   // [wpb] the mine, the water, a table
        double reach = roams ? Villages.townReach(s.village) + ROAM : NEAR_POST;
        if (s.role == ShiftRole.MINE) reach = Math.max(reach, WorkShifts.mineReach(level, s));      // [wpb] the mine lies out past the town
        BlockPos from = roams ? v.centre() : s.post;
        boolean away = p.level() != level || Math.sqrt(p.blockPosition().distSqr(from)) > reach && !(s.role == ShiftRole.SMELT && s.task != null)
            && !(s.role == ShiftRole.DECK && DeckShifts.aboard(level, p, s))    // [harbour] a hand sails with his ship
            && now >= s.backBy;                                             // [work97] on the way back from work it was lent to
        if (away) {
            if (s.awaySince < 0) {
                s.awaySince = now;
                p.displayClientMessage(Component.literal("You've left your post: come back within 30 seconds or the shift ends.").withStyle(ChatFormatting.RED), true);
            } else if (now - s.awaySince > AWAY) {
                end(level, p, s, "You left your post.");
                return;
            }
        } else {
            s.awaySince = -1;
        }
        Task t = s.task;
        if (t != null) {
            if (now - t.started > GIVE_UP_PARS * t.par + 600) {
                ShiftTasks.release(level, p, s, t);
                failed(level, p, s, "Too slow: the " + t.kind + " task was given up, unpaid.");
            } else {
                if (s.lent != null) s.noWork += 20;                         // [work97] nothing at its own work: its aim asks less
                ShiftTasks.watch(level, p, s, t);
            }
        } else if (now - s.lastFind >= 20) {
            s.lastFind = now;
            ShiftTasks.next(level, p, s, v);
            if (s.task != null) s.dry = s.lent != null ? ShiftTasks.LEND : 0;
            else if ((s.dry += 20) >= DRY && !waits(s.role)) { dry(level, p, s, v); return; }
        }
        // [worth93] Goods' deposit kept with the player too: a crash (no end of shift) gives it back at the next login.
        CompoundTag root = Earnings.data(p);
        if (s.task != null && s.task.deposit > 0 && s.task.leg == 1) root.putInt("held", s.task.deposit);
        else if (root.contains("held")) root.remove("held");
        if (s.role == ShiftRole.WATCH && !away) Beats.felt(s.village, p.blockPosition(), now);   // [worth93] a player on the watch is the watch: folk with a mind to mischief think again
        hud(p, s, false);
    }

    /** [worth93] How long with nothing to do before a shift is called off kindly (ticks). */
    static final long DRY = 1200L;

    /** The jobs where waiting for the next one is the job itself. */
    static boolean waits(ShiftRole r) {
        return r == ShiftRole.COUNTER || r == ShiftRole.WAITER || r == ShiftRole.COOK || r == ShiftRole.WATCH || r == ShiftRole.FISH || r == ShiftRole.DECK;
    }

    /** [worth93] A minute with nothing to be had: the shift called off with no black mark, and what else is going, named. */
    static void dry(ServerLevel level, ServerPlayer p, Shift s, Villages.Village v) {
        s.cutShort = true;
        Offer best = null;
        double pay = payLevel(v.id());
        for (ShiftRole r : ShiftRole.values()) {
            if (r == s.role) continue;
            Offer o = offer(level, v, p, r, pay);
            if (o == null || !o.whyNot().isEmpty() || best != null && best.perTask() >= o.perTask()) continue;
            best = o;
        }
        end(level, p, s, "There's no more of it to be had just now. Not your doing, and nobody'll hold it against you.");
        if (best != null) p.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "There's work going as %s, at %s: about %.1f coin a task. It's on the Jobs page, under Day work.",
            best.title().toLowerCase(Locale.ROOT), best.role().place, best.perTask())).withStyle(ChatFormatting.YELLOW));
    }

    /** [worth93] How near its post a player with a standing job is when it has turned up for work (blocks). */
    static final int TURN_UP = 24;

    private static CompoundTag root(Player p) {
        return Earnings.data(p);
    }

    /** A standing job's day: when its hours open and the player is in the town, its shift starts. */
    static void standingDue(ServerLevel level, ServerPlayer p) {
        if (level.getGameTime() % 100 >= 20) return;                         // looked at every five seconds
        due(level, p);
    }

    private static void due(ServerLevel level, ServerPlayer p) {
        String[] job = standing(p);
        if (job == null) return;
        long day = level.getDayTime() / 24000L;
        if (Earnings.data(p).getLong("standingDay") == day) return;
        Villages.Village v = Villages.get(Earnings.uuid(job[0]));
        ShiftRole r = ShiftRole.of(job[1]);
        if (v == null || r == null) { setStanding(p, null, null); return; }
        Villages.Village here = PlayerServices.townAt(level, p.blockPosition());
        if (here == null || !here.id().equals(v.id())) return;
        Offer o = offer(level, v, p, r, payLevel(v.id()));
        if (WorkLife.employee(p, v.id(), r) && DaysOff.free(p, WorkLife.job(p), day)) return;   // [chores101] its day off, unless it asked to work it
        if (o != null && o.whyNot().isEmpty()) {
            // [worth93] Clocked on by turning up: a player across the town, busy with its own day, was put on shift where it
            // stood, marched off its "post" half a minute later, and had it down as walking off the job.
            if (Math.sqrt(p.blockPosition().distSqr(o.post())) > TURN_UP) {
                if (root(p).getLong("dueTold") != day) {
                    root(p).putLong("dueTold", day);
                    p.sendSystemMessage(Component.literal("There's a shift waiting for you as " + o.title().toLowerCase(Locale.ROOT) + ", at " + r.place
                        + ". It starts when you get there.").withStyle(ChatFormatting.GREEN));
                    if (!PlayerJobs.employed(p)) WorkWay.showMe(p, o.post(), "Your shift: " + r.place);
                }
                return;
            }
            p.sendSystemMessage(Component.literal("Your standing job: your shift as " + o.title().toLowerCase(Locale.ROOT) + " starts now.")
                .withStyle(ChatFormatting.GREEN));
            start(level, p, v, r, true, o);
            return;
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.level() instanceof ServerLevel level) {
            Shift s = ON.get(p.getUUID());
            if (s != null) { s.cutShort = true; end(level, p, s, "You left the game."); }
        }
    }

    /** A plate or a load still in hand from a shift a restart cut short: back where it belongs, not kept. */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        Player p = e.getEntity();
        Villages.Village near = p.level() instanceof ServerLevel sl ? PlayerServices.townAt(sl, p.blockPosition()) : null;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            CustomData d = st.get(DataComponents.CUSTOM_DATA);
            if (d == null || !d.copyTag().contains(MARK) || HaulContracts.MARK.equals(d.copyTag().getString(MARK))) continue;
            // [worth93] The stores' own goods go back to the stores (a lent rod was never theirs).
            if (near != null && !d.copyTag().getString(MARK).equals("rod")) Market.intoStores((ServerLevel) p.level(), near.id(), ShiftTasks.strip(st.copy()));
            p.getInventory().setItem(i, ItemStack.EMPTY);
        }
        int held = Earnings.data(p).getInt("held");
        Earnings.data(p).remove("held");
        if (held > 0) {
            Earnings.giveCoins(p, held);
            p.sendSystemMessage(Component.literal("Your last shift was cut off. The load's back with the stores, and here's your deposit: " + held
                + (held == 1 ? " coin." : " coins.")).withStyle(ChatFormatting.GOLD));
        }
    }

    // ------------------------------------------------------------------ the HUD

    private static final Map<UUID, CompoundTag> LAST_HUD = new ConcurrentHashMap<>();

    /** The HUD's state as the server has it: sent when it changed (or every few seconds to keep the clock true). */
    static void hud(ServerPlayer p, Shift s, boolean force) {
        if (!(p.level() instanceof ServerLevel level)) return;
        CompoundTag t = hudTag(level, p, s);
        CompoundTag cmp = t.copy();
        cmp.remove("now");
        int print = cmp.hashCode();
        long now = level.getGameTime();
        LAST_HUD.put(p.getUUID(), t);
        if (!force && print == s.lastPrint && now - s.lastSent < 100) return;
        s.lastPrint = print;
        s.lastSent = now;
        Earnings.send(p, EarnPayload.HUD, t);
    }

    static CompoundTag hudTag(ServerLevel level, ServerPlayer p, Shift s) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("active", true);
        t.putString("role", s.role.id);
        t.putString("title", s.title());
        t.putString("town", Villages.name(s.village));
        t.putLong("now", level.getGameTime());
        t.putLong("ends", s.ends);
        t.putInt("tasks", s.tasks);
        t.putInt("pay", s.pay);
        if (WorkLife.employee(p, s.village, s.role)) t.putString("payWords", WorkLife.payLine(p));   // [worth93] a wage, not "0c"
        t.putInt("tips", s.tips);
        t.putInt("starsX10", s.tasks == 0 ? 0 : Math.round(s.starTotal * 10f / s.tasks));
        int xp = xp(p, s.role);
        t.putString("level", EarnMath.LEVELS[EarnMath.level(xp)]);
        t.putFloat("progress", (float) EarnMath.levelProgress(xp));
        Task task = s.task;
        if (task != null) {
            t.putString("task", task.text);
            t.putLong("taskStarted", task.started);
            t.putLong("par", task.par);
            if (task.target != null) t.putIntArray("target", new int[]{ task.target.getX(), task.target.getY(), task.target.getZ() });
            if (task.entity >= 0) t.putInt("entity", task.entity);
            if (!task.marks.isEmpty()) {
                int[] m = new int[task.marks.size() * 3];
                for (int i = 0; i < task.marks.size(); i++) {
                    m[3 * i] = task.marks.get(i).getX();
                    m[3 * i + 1] = task.marks.get(i).getY();
                    m[3 * i + 2] = task.marks.get(i).getZ();
                }
                t.putIntArray("marks", m);
            }
            if (task.readyAt > 0) {
                t.putLong("readyAt", task.readyAt);
                t.putLong("burnAt", task.burnAt);
            }
            t.putInt("mistakes", task.mistakes);
        } else {
            t.putString("task", ShiftTasks.idleWords(s));
        }
        if (!s.last.isEmpty()) {
            t.putString("last", s.last);
            t.putInt("lastStars", s.lastStars);
            t.putLong("lastAt", s.lastAt);
        }
        String aim = WorkLife.aimLine(p, s);                                // [wpb] the job card's aim, on the HUD
        if (!aim.isEmpty()) t.putString("aim", aim);
        if (s.howTo && level.getGameTime() - s.started < 600) {
            ListTag how = new ListTag();
            for (String line : s.role.howTo) how.add(StringTag.valueOf(line));
            t.put("howTo", how);
        }
        return t;
    }

    // ------------------------------------------------------------------ talk

    private static final Map<String, Long> ASKED = new ConcurrentHashMap<>();

    /** "Any shifts going?": the open jobs in the folk's town in a line or two; asked again of the boss of one, it is taken. */
    public static String talk(VillageFolkEntity f, Player p) {
        UUID id = f.ownerId();
        if (id == null || !(f.level() instanceof ServerLevel level) || !(p instanceof ServerPlayer sp)) return "I couldn't say.";
        Villages.Village v = Villages.get(id);
        if (v == null) return "I couldn't say.";
        List<Offer> open = new ArrayList<>();
        Offer mine = null;
        for (Offer o : offers(level, v, p)) {
            if (!o.whyNot().isEmpty()) continue;
            open.add(o);
            if (o.role().bosses.contains(f.stationTask()) || RoadPosts.bosses(f, o.role())) mine = o;   // [roles-e] a post's own
        }
        if (onShift(p)) return "You're on a shift already. Get on with it!";
        String key = f.getUUID() + "/" + p.getUUID();
        Long asked = ASKED.get(key);
        long now = level.getGameTime();
        if (mine != null && asked != null && now - asked < 1200) {
            ASKED.remove(key);
            String said = take(sp, id, mine.role().id, false);
            return said.isEmpty() ? "Right, you're on. " + mine.role().howTo.get(0) : said;
        }
        if (open.isEmpty()) return "No shifts going just now. Try the board in the morning.";
        ASKED.put(key, now);
        if (mine != null) {
            return String.format(Locale.ROOT, "I could use a %s: %s, about %.1f coin a task. Ask me again and it's yours.",
                mine.title().toLowerCase(Locale.ROOT), mine.hours(), mine.perTask());
        }
        StringBuilder sb = new StringBuilder("There's work going: ");
        for (int i = 0; i < Math.min(3, open.size()); i++) {
            if (i > 0) sb.append(", ");
            sb.append(open.get(i).title().toLowerCase(Locale.ROOT));
        }
        return sb.append(". Your Earnings page has the details.").toString();
    }

    // ------------------------------------------------------------------ tests

    /** Tests: the HUD as last sent to this player. */
    @Nullable
    public static CompoundTag hudForTests(Player p) {
        return LAST_HUD.get(p.getUUID());
    }

    /** The shift's tasks, pay, stars, failures and pay carried (hundredths) so far, or null off shift. */
    @Nullable
    static int[] state(Player p) {
        Shift s = ON.get(p.getUUID());
        return s == null ? null : new int[]{ s.tasks, s.pay, s.starTotal, s.failed, (int) Math.round(s.carry * 100) };
    }

    /** Tests: {tasks, pay, starTotal, failed, carryX100}, or null. */
    @Nullable
    public static int[] stateForTests(Player p) {
        return state(p);
    }

    /** Tests: a right-click at work, as the block's use would be. True if it was the task's. */
    public static boolean useForTests(ServerLevel level, ServerPlayer p, BlockPos at) {
        Shift s = ON.get(p.getUUID());
        return s != null && s.task != null && ShiftTasks.use(level, p, s, s.task, at);
    }

    /** Tests: the counter screen's Serve. */
    public static String serveForTests(ServerLevel level, ServerPlayer p, UUID folk) {
        return ShiftTasks.serve(level, p, folk);
    }

    /** Tests: the last task's line ("★★★★★ — served in 1s, par 12s"). */
    public static String lastForTests(Player p) {
        Shift s = ON.get(p.getUUID());
        return s == null ? "" : s.last;
    }

    /** Tests: run the shift's second now. */
    public static void secondForTests(ServerLevel level, ServerPlayer p) {
        Shift s = ON.get(p.getUUID());
        if (s != null) {
            s.lastFind = -100;
            second(level, p, s);
        }
    }

    /** Tests: [worth93] as if so long had passed on shift with nothing to be had. */
    public static void dryForTests(Player p, long ticks) {
        Shift s = ON.get(p.getUUID());
        if (s != null) { s.dry = ticks; s.noWork += ticks; }
    }

    /** Tests: [worth93] a standing job's morning look (standingDue's own five-second gate aside). */
    public static void dueForTests(ServerLevel level, ServerPlayer p) {
        due(level, p);
    }

    /** Tests: end the shift now. */
    public static void endForTests(ServerLevel level, ServerPlayer p) {
        Shift s = ON.get(p.getUUID());
        if (s != null) end(level, p, s, "Test over.");
    }

    /** Tests: the player's standing job's role id, or null. */
    @Nullable
    public static String standingForTests(Player p) {
        String[] s = standing(p);
        return s == null ? null : s[1];
    }

    /** Tests: set the player's experience at a job. */
    public static void xpForTests(Player p, ShiftRole r, int xp) {
        skills(p).putInt(r.id, xp);
    }

    /** Tests: the current task's marked place, or null. */
    @Nullable
    public static BlockPos targetForTests(Player p) {
        Shift s = ON.get(p.getUUID());
        return s == null || s.task == null ? null : s.task.target;
    }

    /** Tests: the current task's text, or null. */
    @Nullable
    public static String taskForTests(Player p) {
        Shift s = ON.get(p.getUUID());
        return s == null || s.task == null ? null : s.task.text;
    }

    /** Tests: the current task's started tick moved back (as if the player took so long). */
    public static void ageTaskForTests(Player p, long ticks) {
        Shift s = ON.get(p.getUUID());
        if (s != null && s.task != null) {
            Task t = s.task;
            Task aged = new Task(t.kind, t.text, t.target, t.started - ticks, t.par);
            copy(t, aged);
            s.task = aged;
        }
    }

    private static void copy(Task a, Task b) {
        b.entity = a.entity;
        b.marks.addAll(a.marks);
        b.mistakes = a.mistakes;
        b.leg = a.leg;
        b.laid = a.laid;
        b.since = a.since;
        b.order = a.order;
        b.line = a.line;
        b.table = a.table;
        b.count = a.count;
        b.deposit = a.deposit;
        b.worth = a.worth;
        b.placeAnchor = a.placeAnchor;
        b.readyAt = a.readyAt;
        b.burnAt = a.burnAt;
        b.folk = a.folk;
        b.to = a.to;
        b.item = a.item;
        b.who = a.who;
        b.plan.addAll(a.plan);
        b.facing = a.facing;
    }
}
