package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Calendar;
import com.jrpetty.mcassistant.entity.Chores;
import com.jrpetty.mcassistant.entity.Leader;
import com.jrpetty.mcassistant.entity.LifeWeights;
import com.jrpetty.mcassistant.entity.Policies;
import com.jrpetty.mcassistant.entity.RestDay;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.WorkHours;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** [chores101] The field on a day off, the holiday called off for want of food, and three times fed in a working day. */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class ChoresGameTests {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private static void books(UUID id, Leader.Plan plan, long day) {
        Leader.booksForTests(id, new Leader.Books(400, 60, 60, 60, 60, 6, plan, day));
    }

    private static String at(net.minecraft.server.level.ServerLevel level, long day, int hour, VillageFolkEntity f) {
        level.setDayTime(day * 24000L + Math.floorMod(hour - 6, 24) * 1000L + 100L);
        Boolean b = WorkHours.shift(f);
        return b == null ? "day's rules" : b ? "at work" : "off";
    }

    /** A farmer on a Saturday: its field first thing and the rest its own; the day through while the town is short; a lumberjack off either way. */
    @GameTest(template = "empty", batch = "zChores1", timeoutTicks = 200)
    public void ch01_the_field_on_a_day_off(GameTestHelper helper) {
        var level = helper.getLevel();
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 163600, 3);
        boolean force = WorkHours.forceForTests, off = WorkHours.cacheOff;
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        try {
            VillageFolkEntity farmer = t.folk().get(0), feller = t.folk().get(1), fisher = t.folk().get(2);
            farmer.setStation(t.heart().offset(20, 0, 20), StationTask.FARM);
            feller.setStation(t.heart().offset(-20, 0, 20), StationTask.WOOD);
            fisher.setStation(t.heart().offset(-20, 0, -20), StationTask.FISH);
            for (VillageFolkEntity f : t.folk()) {
                f.setWorkZone(com.jrpetty.mcassistant.entity.WorkZone.around(f.blockPosition().offset(20, 0, 20), 4, 2));
                LifeWeights.setForTests(f);
            }
            long sat = 700 + Calendar.daysTo(700, Calendar.Day.SATURDAY);
            books(t.id(), Leader.Plan.STEADY, sat);
            String fed = at(level, sat, 8, farmer) + ", " + at(level, sat, 13, farmer) + "; feller " + at(level, sat, 8, feller) + "; fisher " + at(level, sat, 8, fisher);
            books(t.id(), Leader.Plan.SHORT, sat);
            String low = at(level, sat, 8, farmer) + ", " + at(level, sat, 13, farmer) + ", " + at(level, sat, 18, farmer) + "; feller " + at(level, sat, 8, feller)
                + "; fisher " + at(level, sat, 13, fisher);
            LOG.info("[chores101] fed: farmer {} | short: farmer {}", fed, low);
            helper.assertTrue(fed.equals("at work, off; feller off; fisher off"), "a fed town: " + fed);
            helper.assertTrue(low.equals("at work, at work, off; feller off; fisher at work"), "a short one: " + low);
            // By the plan alone: turns while the larder is full, church first of a Sunday, and neither while there is nothing to eat.
            helper.assertTrue(Chores.tillForTests(true, Leader.Plan.PLENTY, true, false) > 0 && Chores.tillForTests(true, Leader.Plan.PLENTY, false, false) == 0, "by turns");
            helper.assertTrue(Chores.tillForTests(true, Leader.Plan.STEADY, true, true) == 0 && Chores.tillForTests(true, Leader.Plan.FAMINE, false, true) == 17, "church, and hunger");
        } finally {
            WorkHours.forceForTests = force;
            WorkHours.cacheOff = off;
        }
        helper.succeed();
    }

    /** A holiday the council voted has no church in it, and is called off by a leader with an empty larder; a Sunday is not. */
    @GameTest(template = "empty", batch = "zChores2", timeoutTicks = 200)
    public void ch02_no_holiday_on_an_empty_larder(GameTestHelper helper) {
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 164400, 2);
        UUID id = t.id();
        Policies.setForTests(id, "holidays", 4);
        long d = 700;
        while (d < 728 && !Policies.holiday(id, d)) d++;
        helper.assertTrue(d < 728 && !Calendar.isWeekend(d), "a holiday in the month, and not on a weekend: day " + d);
        String morning = RestDay.now(id, d * 24000L + 2000L);
        long sun = d + Calendar.daysTo(d, Calendar.Day.SUNDAY);
        String church = RestDay.now(id, sun * 24000L + 2000L);
        boolean before = RestDay.today(id, d), called = RestDay.callOffForTests(id, d), after = RestDay.today(id, d);
        boolean sunday = RestDay.callOffForTests(id, sun) || !RestDay.today(id, sun);
        LOG.info("[chores101] day {} ({}): {}; a Sunday: {}; called off {}", d, Calendar.day(d), morning, church, called);
        helper.assertTrue("a holiday".equals(morning), "a holiday's morning: " + morning);
        helper.assertTrue(before && called && !after, "called off: " + before + ", " + called + ", " + after);
        helper.assertTrue(!sunday, "a Sunday stays a Sunday");
        Policies.clearForTests(id, "holidays");
        helper.succeed();
    }

    /** Its midday meal eaten, the next ration at its work is a while off. */
    @GameTest(template = "empty", batch = "zChores3", timeoutTicks = 200)
    public void ch03_a_meal_is_a_meal(GameTestHelper helper) {
        var level = helper.getLevel();
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 165200, 2);
        VillageFolkEntity f = t.folk().get(1);
        f.setStation(t.heart().offset(20, 0, 20), StationTask.WOOD);
        f.insertGiven(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 8));
        level.setDayTime(702 * 24000L + 6200L);
        f.tickCount += 30000;                                            // (a long while since anything)
        boolean due = f.rationDueForTests();
        com.jrpetty.mcassistant.entity.Meals.tick(f);
        boolean still = f.rationDueForTests();
        LOG.info("[chores101] a ration due before the meal {}, after it {}; {}", due, still, com.jrpetty.mcassistant.entity.Meals.line(f));
        helper.assertTrue(due && !still, "a ration due before " + due + ", after " + still + "; " + com.jrpetty.mcassistant.entity.Meals.line(f)
            + "; " + com.jrpetty.mcassistant.entity.Meals.heldForTests(f));
        helper.succeed();
    }

    /** A player with a job has its employer's Saturday and Sunday: nothing missed, no shift of its own accord, half as much again if it works one. */
    @GameTest(template = "empty", batch = "zChores4", timeoutTicks = 300)
    public void ch04_a_players_weekend(GameTestHelper helper) {
        var level = helper.getLevel();
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 166000, 3);
        helper.runAtTickTime(5, () -> {
            boolean force = WorkHours.forceForTests;
            WorkHours.forceForTests = true;
            try {
                long mon = 700, sat = 705, sun = 706;
                level.setDayTime(mon * 24000L + 2000L);
                var p = WorkWorthGameTests.player(helper, t, t.heart(), 0);
                com.jrpetty.mcassistant.entity.WorkLife.hireForTests(level, p, t.id(), "town:FARM", "The town's fields", "FARM", 8, false);
                books(t.id(), Leader.Plan.STEADY, sat);
                String offs = com.jrpetty.mcassistant.entity.DaysOff.wordsForTests(p, mon);
                boolean friday = com.jrpetty.mcassistant.entity.DaysOff.todayForTests(level, p, 704, 3000), saturday = com.jrpetty.mcassistant.entity.DaysOff.todayForTests(level, p, sat, 3000);
                // Seven days of it in town: five worked, the weekend not. Nothing is said, and nothing counted.
                for (long d = mon; d < sat; d++) com.jrpetty.mcassistant.entity.WorkLife.dayForTests(p, d, 8, 7, true);
                for (long d = sat; d <= sun; d++) {
                    com.jrpetty.mcassistant.entity.WorkLife.dayForTests(p, d, 0, 7, true);
                    com.jrpetty.mcassistant.entity.DaysOff.todayForTests(level, p, d, 3000);
                    com.jrpetty.mcassistant.entity.WorkLife.workThereForTests(p, d, 6000, 0);
                }
                com.jrpetty.mcassistant.village.Ledger.addCoins(t.id(), 400);
                WorkWorthGameTests.backdate(p, mon);
                level.setDayTime(707 * 24000L + 2000L);
                int had = WorkWorthGameTests.coins(p);
                String week = com.jrpetty.mcassistant.entity.WorkLife.morningForTests(level, p, 707);
                int five = WorkWorthGameTests.coins(p) - had;
                // The Saturday after, worked, because it asked to.
                boolean before = com.jrpetty.mcassistant.entity.DaysOff.todayForTests(level, p, 712, 3000);
                com.jrpetty.mcassistant.entity.DaysOff.askForTests(p, 712);
                boolean asked = com.jrpetty.mcassistant.entity.DaysOff.todayForTests(level, p, 712, 3000);
                com.jrpetty.mcassistant.entity.WorkLife.dayForTests(p, 712, 8, 7, true);
                level.setDayTime(713 * 24000L + 2000L);
                had = WorkWorthGameTests.coins(p);
                com.jrpetty.mcassistant.entity.WorkLife.morningForTests(level, p, 713);
                int extra = WorkWorthGameTests.coins(p) - had;
                String line = com.jrpetty.mcassistant.entity.DaysOff.lineForTests(p, sat);
                books(t.id(), Leader.Plan.SHORT, sat);
                String hungry = com.jrpetty.mcassistant.entity.DaysOff.lineForTests(p, sat);
                LOG.info("[chores101] days off {}; five days {}c '{}'; a Saturday {}c; {} / {}", offs, five, week, extra, line, hungry);
                Kit.noLeftoverPlayers(level);
                helper.assertTrue(offs.equals("Saturday and Sunday"), "its days off: " + offs);
                helper.assertTrue(!friday && saturday && before && !asked, "off on the Saturday alone, and not once it asked to work: " + friday + saturday + before + asked);
                helper.assertTrue(five == 40 && !week.contains("word") && !week.contains("warning"), "paid for the five and no word said of the two: " + five + ", " + week);
                helper.assertTrue(extra == 12, "half as much again: " + extra);
                helper.assertTrue(line.contains("Saturday") && hungry.contains("short of food"), line + " / " + hungry);
            } finally {
                WorkHours.forceForTests = force;
            }
            helper.succeed();
        });
    }
}
