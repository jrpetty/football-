package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [chores101] A player's days off. The folk beside it at the bench had their weekend, and it hadn't: its shift came round on a
 * Saturday, a Sunday and a holiday like any other day, and a day of them spent in town without working it went down as a day missed,
 * then as a strike, then as the sack.
 *
 * <p>A job's days off are its employer's: the days the business is shut, or the town's works, and any holiday (WorkHours, RestDay). On
 * one of them no shift starts by itself and nothing is missed. Whoever would sooner work starts the day's shift from the Jobs page, and
 * a day off worked pays half as much again, out of the same till as the rest of its wages. An employer that keeps a rota has its own
 * say (Rota).
 */
public final class DaysOff {

    private DaysOff() {}

    /** What a day off worked pays, against any other day: a rota's overtime rate. */
    public static final double PAY = Rota.OVERTIME_RATE;

    /** Is this one of the job's days off? (Never of a job on a rota: its manager's rota says.) */
    static boolean off(Player p, CompoundTag j, long day) {
        if (!j.contains("role") || !j.hasUUID("town") || p instanceof ServerPlayer sp && Rota.forHand(sp) != null) return false;
        UUID town = j.getUUID("town");
        if (!WorkHours.kept(town, day)) return false;
        return !Calendar.isRestDay(day) && RestDay.today(town, day) || shut(j, town, day);          // a holiday is everybody's
    }

    /** Is its employer shut on this day of the week? */
    private static boolean shut(CompoundTag j, UUID town, long day) {
        String e = j.getString("employer");
        Business b = e.startsWith("firm:") ? Businesses.of(town, e.substring(5)) : null;
        return !(b != null ? WorkHours.hoursOf(town, b) : WorkHours.town(town)).openOn(Calendar.dow(day));
    }

    /** The days of the week the job has off, in words ("Saturday and Sunday"), or "" if none. */
    static String words(CompoundTag j, long today) {
        if (!j.contains("role") || !j.hasUUID("town") || !WorkHours.kept(j.getUUID("town"), today)) return "";
        List<String> l = new ArrayList<>();
        long monday = today - Calendar.dow(today);
        for (long d = monday; d < monday + 7; d++) if (shut(j, j.getUUID("town"), d)) l.add(Calendar.name(d));
        return l.isEmpty() ? "" : l.size() == 1 ? l.get(0) : String.join(", ", l.subList(0, l.size() - 1)) + " and " + l.get(l.size() - 1);
    }

    /** It means to work today, day off or not (the Jobs page's button). */
    static void ask(ServerPlayer p, CompoundTag j, long day) {
        if (!off(p, j, day)) return;
        CompoundTag d = WorkLife.day(j, day);
        d.putBoolean("doff", true);
        d.putBoolean("dask", true);
        WorkLife.save(p, j);
    }

    /** Off today, and not asked to work it: no shift starts by itself (Shifts.due), and nobody says one is about to. */
    static boolean free(ServerPlayer p, CompoundTag j, long day) {
        return off(p, j, day) && !WorkLife.day(j, day).getBoolean("dask");
    }

    /** Every five seconds (WorkLife.present): the day put down as a day off, the player told once, in town by day. True if it is having it. */
    static boolean today(ServerLevel level, ServerPlayer p, CompoundTag j, long day, long time) {
        if (!off(p, j, day)) return false;
        CompoundTag d = WorkLife.day(j, day);
        if (!d.getBoolean("doff")) {
            d.putBoolean("doff", true);
            WorkLife.save(p, j);
        }
        if (d.getBoolean("dask")) return false;
        if (!d.getBoolean("dtold") && time < 11000L && !Shifts.onShift(p)) {
            Villages.Village here = PlayerServices.townAt(level, p.blockPosition());
            if (here != null && here.id().equals(j.getUUID("town"))) {
                d.putBoolean("dtold", true);
                WorkLife.save(p, j);
                p.sendSystemMessage(Component.literal(line(j, day)).withStyle(ChatFormatting.GOLD));
            }
        }
        return true;
    }

    /** What it is told of a morning. */
    static String line(CompoundTag j, long day) {
        UUID town = j.getUUID("town");
        boolean holiday = !Calendar.isRestDay(day) && RestDay.today(town, day);
        String s = holiday ? "It's a holiday in " + Villages.name(town) + ", and the day's your own. There are games on the square from half past nine."
            : Calendar.isRestDay(day) ? "It's Sunday, and the day's your own. There's the service at seven and games on the square after it."
            : Market.marketDay(town, day) ? "It's " + Calendar.name(day) + ", your day off, and market day. The stalls are on the square."
            : "It's " + Calendar.name(day) + ", your day off.";
        ShiftRole r = ShiftRole.of(j.getString("role"));
        boolean land = r == ShiftRole.FARM && Leader.widening(town);
        return s + (land ? " The town's short of food, though, and its farmers are working through. The field's open if you'll come:"
            : " If you'd sooner work, start the shift from the Jobs page:") + " a day off pays half as much again.";
    }

    /** What a day worked is paid: half as much again if it was a day off. */
    static int pay(CompoundTag dayRec, int due) {
        return dayRec.getBoolean("doff") ? (int) Math.round(due * PAY) : due;
    }

    /** Tests: this player's day off, as every five seconds sees it; and what the morning says of it. */
    public static boolean todayForTests(ServerLevel level, ServerPlayer p, long day, long time) {
        return today(level, p, PlayerJobs.job(p), day, time);
    }

    public static String lineForTests(ServerPlayer p, long day) {
        return line(PlayerJobs.job(p), day);
    }

    public static void askForTests(ServerPlayer p, long day) {
        ask(p, PlayerJobs.job(p), day);
    }

    public static String wordsForTests(ServerPlayer p, long day) {
        return words(PlayerJobs.job(p), day);
    }
}
