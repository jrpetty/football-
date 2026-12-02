package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [mayormind] The pure sums behind manners, wages by industry and the town's questions, checked without a world: the tone
 * of what is said, the diminishing return of nice words, the worth of knowing many folk, what a wage does to spirits and
 * pace, when a trade grumbles and strikes, when a rise is wasted, who is drawn to better pay, a folk leader's pay sums, and
 * that every end of every axis has its questions and lines.
 */
class TownMindMathTest {

    @Test
    void readsTheTone() {
        assertEquals(MannersMath.Tone.INSULT, MannersMath.read("You're useless").tone());
        assertEquals(MannersMath.Tone.INSULT, MannersMath.read("you idiot, get out of here").tone());
        assertEquals(MannersMath.Tone.THREAT, MannersMath.read("Do that again and I'll burn your house down").tone());
        assertEquals(MannersMath.Tone.RUDE, MannersMath.read("Get out of my way").tone());
        assertEquals(MannersMath.Tone.KIND, MannersMath.read("You're very good at your work").tone());
        assertEquals(MannersMath.Tone.KIND, MannersMath.read("Thank you for all you do here").tone());
        assertEquals(MannersMath.Tone.KIND, MannersMath.read("Your bread is lovely").tone());
        assertEquals(MannersMath.Tone.POLITE, MannersMath.read("Good morning").tone());
        assertEquals(MannersMath.Tone.KIND, MannersMath.read("You're so brave").tone());
        assertEquals(MannersMath.Tone.KIND, MannersMath.read("You're wonderful at this").tone());
        // Not aimed, or turned by a "not": no harm meant.
        assertEquals(MannersMath.Tone.NEUTRAL, MannersMath.read("Did you hear the awful news about the bridge?").tone());
        assertEquals(MannersMath.Tone.NEUTRAL, MannersMath.read("You're not useless, whatever they say").tone());
        assertEquals(MannersMath.Tone.NEUTRAL, MannersMath.read("How's your cow doing?").tone());
        assertEquals(MannersMath.Tone.NEUTRAL, MannersMath.read("The weather is rubbish").tone());
        assertTrue(MannersMath.read("you're a terrible cook").tone().bad());
        assertTrue(MannersMath.read("You're lovely, but you're an idiot").tone().bad(), "a kind word with a sneer is a sneer");
    }

    @Test
    void niceWordsDoNotFarm() {
        assertEquals(1.0, MannersMath.diminish(1));
        assertEquals(0.5, MannersMath.diminish(2));
        assertEquals(0.25, MannersMath.diminish(3));
        assertEquals(0.0, MannersMath.diminish(4));
        double day = 0;
        for (int i = 1; i <= 10; i++) day += MannersMath.kindWorth(2, i, false);
        assertTrue(day < 2.0, "ten compliments to one folk in a day are worth under two: " + day);
        double many = 0;
        for (int i = 0; i < 10; i++) many += MannersMath.kindWorth(2, 1, true);
        assertTrue(many > day * 4, "one each to ten folk is worth far more: " + many);
        assertEquals(MannersMath.gist("You're very good at your work, Bree", "Bree"), MannersMath.gist("you're good at your work!", ""),
            "the same compliment, said again, is the same compliment");
        assertEquals(0, MannersMath.warmth(2, 4, false, false), "no warmth past the third");
    }

    @Test
    void nastinessCostsMoreInFrontOfOthers() {
        double alone = MannersMath.nastyCost(-3, 0, 10), seen = MannersMath.nastyCost(-3, 2, 10), friend = MannersMath.nastyCost(-3, 0, 50);
        assertTrue(seen > alone && friend > alone);
        assertTrue(MannersMath.hurt(MannersMath.Tone.THREAT, false) > MannersMath.hurt(MannersMath.Tone.INSULT, false));
        assertTrue(MannersMath.faded(-10, 5) < MannersMath.faded(10, 5) * -0.9, "a sour name fades slower than a sweet one");
    }

    @Test
    void breadthCountsMoreThanOneFriend() {
        assertEquals(0, MannersMath.breadth(1, 1, 1));
        assertTrue(MannersMath.breadth(12, 6, 8) >= 9);
        assertTrue(MannersMath.breadth(12, 6, 8) <= 10);
        assertTrue(MannersMath.breadth(10, 1, 1) < MannersMath.breadth(10, 5, 6), "across trades and families counts more");
        assertEquals(16, MannersMath.part(10, 99));
        assertEquals(-15, MannersMath.part(0, -99));
    }

    @Test
    void wagesBySupply() {
        assertEquals(IndustryMath.Supply.SHORT, IndustryMath.supply(0.3, true));
        assertEquals(IndustryMath.Supply.TIGHT, IndustryMath.supply(0.8, true));
        assertEquals(IndustryMath.Supply.ENOUGH, IndustryMath.supply(1.5, true));
        assertEquals(IndustryMath.Supply.PLENTY, IndustryMath.supply(3.0, true));
        assertEquals(IndustryMath.Supply.IDLE, IndustryMath.supply(0.0, false));
        assertEquals(140, IndustryMath.clampPay(160));
        assertEquals(70, IndustryMath.clampPay(10));
        assertEquals(11, IndustryMath.pay(10, 110));
        assertTrue(IndustryMath.mood(120) > 0 && IndustryMath.mood(80) < 0);
        assertTrue(IndustryMath.workPercent(120, false) > 0 && IndustryMath.workPercent(80, false) < 0);
        assertTrue(IndustryMath.workPercent(120, true) <= -50, "a strike stops the work");
        assertTrue(IndustryMath.grumbles(85, 60, IndustryMath.Supply.SHORT));
        assertFalse(IndustryMath.grumbles(100, 20, IndustryMath.Supply.SHORT), "nobody grumbles at the going rate");
        assertTrue(IndustryMath.strikes(80, 40, IndustryMath.Supply.SHORT, 2));
        assertFalse(IndustryMath.strikes(80, 40, IndustryMath.Supply.SHORT, 1), "two mornings of grumbling first");
        assertTrue(IndustryMath.wasted(110, 110, IndustryMath.Supply.PLENTY) >= 9);
        assertEquals(0, IndustryMath.wasted(110, 110, IndustryMath.Supply.SHORT));
        assertTrue(IndustryMath.drawn(90, IndustryMath.Supply.ENOUGH, 120, IndustryMath.Supply.SHORT));
        assertFalse(IndustryMath.drawn(90, IndustryMath.Supply.SHORT, 120, IndustryMath.Supply.SHORT), "never out of a trade short itself");
        assertFalse(IndustryMath.drawn(100, IndustryMath.Supply.ENOUGH, 105, IndustryMath.Supply.SHORT), "a tenth more at least");
        assertEquals(30, IndustryMath.spread(new int[]{ 90, 120, 100 }));
    }

    @Test
    void aFolkLeadersPaySums() {
        assertEquals(105, IndustryMath.aiTarget(100, IndustryMath.Supply.SHORT, 10, 0, 0));
        assertEquals(95, IndustryMath.aiTarget(100, IndustryMath.Supply.PLENTY, 10, 0, 0));
        assertEquals(95, IndustryMath.aiTarget(100, IndustryMath.Supply.SHORT, 1, 0, 0), "a thin treasury comes first");
        assertEquals(105, IndustryMath.aiTarget(100, IndustryMath.Supply.ENOUGH, 10, 1.0, 0), "a martial town's watch drifts up");
        assertEquals(100, IndustryMath.aiTarget(100, IndustryMath.Supply.ENOUGH, 10, 0, 0));
        assertTrue(IndustryMath.aiTarget(130, IndustryMath.Supply.SHORT, 10, 1.0, 0) == 130, "up to its top and no further");
    }

    @Test
    void everyEndHasItsQuestionsAndLines() {
        for (Ethos.Axis a : Ethos.Axis.values()) {
            for (boolean plus : new boolean[]{ true, false }) {
                assertTrue(MindQuestions.size(a, plus) >= 6, a + (plus ? "+" : "-") + " has six questions at least");
                for (CampaignTrail.Question q : MindQuestions.pool(a, plus)) {
                    assertEquals(3, q.answers().length);
                    assertEquals(a, q.axis());
                    int sum = 0, toward = 0;
                    for (int l : q.lean()) { sum += Math.abs(l); if (l == (plus ? 1 : -1)) toward++; }
                    assertEquals(2, sum, "one answer each way and one in the middle: " + q.ask());
                    assertEquals(1, toward);
                }
                for (String kind : new String[]{ "glad", "sour", "wish", "ask" }) {
                    assertTrue(MindLines.ways(MindLines.pole(a, plus), kind) >= 6, a + (plus ? "+" : "-") + " " + kind + " has six ways");
                }
            }
        }
        for (MindLines.Kind k : MindLines.Kind.values()) assertTrue(MindLines.ways(k) >= 6, k + " has six ways");
    }

    @Test
    void martialQuestionsAreMartial() {
        boolean conquest = false;
        for (CampaignTrail.Question q : MindQuestions.pool(Ethos.Axis.WAR, true)) {
            String s = q.ask().toLowerCase();
            if (s.contains("{rival}") || s.contains("armoury") || s.contains("wall") || s.contains("drill")) conquest = true;
        }
        assertTrue(conquest);
        for (CampaignTrail.Question q : MindQuestions.pool(Ethos.Axis.TRADE, true)) {
            String s = q.ask().toLowerCase();
            assertFalse(s.contains("armoury"), "a mercantile town asks of trade: " + s);
        }
    }
}
