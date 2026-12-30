package com.jrpetty.mcassistant.village;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.jrpetty.mcassistant.village.TalkWords.About;
import com.jrpetty.mcassistant.village.TalkWords.Fact;
import com.jrpetty.mcassistant.village.TalkWords.Follow;
import com.jrpetty.mcassistant.village.TalkWords.Meet;
import com.jrpetty.mcassistant.village.TalkWords.Message;
import com.jrpetty.mcassistant.village.TalkWords.Word;

/** [talk104] What is meant by the things people say in the middle of a talk. */
class TalkWordsTest {

    @Test
    void wordsThatLeanOnTheLast() {
        assertEquals(Follow.WHY, TalkWords.follow("Why?"));
        assertEquals(Follow.WHY, TalkWords.follow("why's that?"));
        assertEquals(Follow.WHY, TalkWords.follow("How come?"));
        assertEquals(Follow.MORE, TalkWords.follow("Go on"));
        assertEquals(Follow.MORE, TalkWords.follow("Tell me more."));
        assertEquals(Follow.REALLY, TalkWords.follow("Really?"));
        assertEquals(Follow.YOU, TalkWords.follow("And you?"));
        assertEquals(Follow.NONE, TalkWords.follow("Why is the storehouse so far from the square, do you think?"));
        assertEquals(Follow.NONE, TalkWords.follow("How are you?"));
        assertEquals(Follow.NONE, TalkWords.follow("Hello"));
        assertEquals(Follow.NONE, TalkWords.follow(""));
    }

    @Test
    void somebodySpokenOf() {
        assertEquals("Where is Ada?", TalkWords.named("Where is she?", "Ada"));
        assertEquals("What do you think of Ada?", TalkWords.named("What do you think of them?", "Ada"));
        assertEquals("Tell Ada I'm sorry", TalkWords.named("Tell him I'm sorry", "Ada"));
        assertEquals("What do people think of me?", TalkWords.named("What do people think of me?", "Ada"));
        assertEquals("Do they like me?", TalkWords.named("Do they like me?", "Ada"), "the town, not Ada");
        assertEquals("Where are they?", TalkWords.named("Where are they?", null));
    }

    @Test
    void aboutOneself() {
        assertEquals(new Fact(About.WORK, "builder"), TalkWords.fact("I'm a builder"));
        assertEquals(new Fact(About.WORK, "master builder"), TalkWords.fact("Oh, I'm just a master builder."));
        assertEquals(new Fact(About.FROM, "the north"), TalkWords.fact("I'm from the north"));
        assertEquals(new Fact(About.LOVES, "pumpkin pie"), TalkWords.fact("I love pumpkin pie!"));
        assertEquals(new Fact(About.LOVES, "cake"), TalkWords.fact("My favourite food is cake"));
        assertEquals(new Fact(About.HATES, "creepers"), TalkWords.fact("I hate creepers"));
        assertEquals(new Fact(About.MAKING, "a lighthouse"), TalkWords.fact("I'm building a lighthouse at the moment"));
        assertEquals("the lighthouse", TalkWords.theOne("a lighthouse"));
        assertEquals("your house", TalkWords.theOne("my house"));
        assertEquals("MINE", TalkWords.tradeOf("miner"));
        assertEquals("", TalkWords.tradeOf("master builder"));
    }

    @Test
    void notAboutOneself() {
        assertNull(TalkWords.fact("I'm a bit lost"));
        assertNull(TalkWords.fact("I love you"));
        assertNull(TalkWords.fact("I like it here"));
        assertNull(TalkWords.fact("I'm sorry"));
        assertNull(TalkWords.fact("I'd like to pay what I owe"));
        assertNull(TalkWords.fact("Do you love cake?"));
        assertNull(TalkWords.fact("I want to buy a house"));
        assertEquals(new Fact(About.AIM, "run this place"), TalkWords.aim("I want to run this place"));
    }

    @Test
    void aTimeAndAPlace() {
        assertEquals(new Meet("the tavern", 0, 12300), TalkWords.meet("Meet me at the tavern tonight"));
        assertEquals(new Meet("the square", 0, TalkWords.AFTER_WORK), TalkWords.meet("Meet me in the square after work"));
        assertEquals(new Meet("the square", 0, 9000), TalkWords.meet("Meet me on the square at three"));
        assertEquals(new Meet("the park", 1, 6000), TalkWords.meet("Shall we meet in the park tomorrow at noon?"));
        assertEquals(new Meet("mine", 0, 12300), TalkWords.meet("Come to my house this evening"));
        assertEquals(new Meet("yours", 0, TalkWords.AFTER_WORK), TalkWords.meet("Let's meet at your place"));
        assertEquals(new Meet("here", 0, 12000), TalkWords.meet("Let's meet here at six"));
        assertEquals(new Meet("the tavern", 0, 13000), TalkWords.meet("meet me at the tavern at 7"));
        assertEquals(new Meet("the square", 1, 3000), TalkWords.meet("Meet me in the square tomorrow at nine in the morning"));
        assertNull(TalkWords.meet("Nice to meet you"));
        assertNull(TalkWords.meet("Come to the mine with me"));
        assertNull(TalkWords.meet("What's the tavern like?"));
    }

    @Test
    void aWordPassedOn() {
        assertEquals(new Message(Word.HELLO, ""), TalkWords.message("Say hello to Ada for me", "Ada"));
        assertEquals(new Message(Word.SORRY, ""), TalkWords.message("Could you tell Ada I'm sorry?", "Ada"));
        assertEquals(new Message(Word.SORRY, ""), TalkWords.message("tell ada that I'm really sorry about the fence", "Ada"));
        assertEquals(new Message(Word.THANKS, ""), TalkWords.message("Tell Ada thank you for the pie", "Ada"));
        assertEquals(new Message(Word.COME, ""), TalkWords.message("Ask Ada to come and see me", "Ada"));
        assertEquals(new Message(Word.LOVE, ""), TalkWords.message("Give Ada my love", "Ada"));
        assertEquals(new Message(Word.SAYS, "i'm building a bridge"), TalkWords.message("Tell Ada I'm building a bridge", "Ada"));
        assertNotNull(TalkWords.message("Please tell Ada the shop is shut", "Ada"));
        assertNull(TalkWords.message("Tell me about Ada", "Ada"));
        assertNull(TalkWords.message("What do you think of Ada?", "Ada"));
        assertNull(TalkWords.message("Ask Ada what the time is", "Ada"));
        assertEquals("they're building a bridge", TalkWords.retold("i'm building a bridge"));
    }

    /** What a player says to "Should I?" */
    /** What is to be brought, how it was put, and where to. */
    @Test
    void broughtToTheDoor() {
        assertEquals(new TalkWords.Delivery("32 oak logs", true, false), TalkWords.delivery("Bring 32 oak logs to my house"));
        assertEquals(new TalkWords.Delivery("64 cobblestone", false, true), TalkWords.delivery("could you deliver 64 cobblestone here?"));
        assertEquals(new TalkWords.Delivery("16 bread", true, false), TalkWords.delivery("Can you have 16 bread sent to my door please"));
        assertEquals(new TalkWords.Delivery("some torches", true, false), TalkWords.delivery("send some torches round to my place"));
        assertEquals(new TalkWords.Delivery("", true, true), TalkWords.delivery("deliver to my house"));
        assertEquals(new TalkWords.Delivery("a cake", true, false), TalkWords.delivery("get a cake sent to my house"));
        for (String s : new String[]{ "have some cake at my house", "get some sleep at my house", "come to my house", "take me to my house", "bring it here", "meet me at my house tomorrow", "I'm at my house", "bring me 16 bread", "where is my house" })
            assertNull(TalkWords.delivery(s), s);
        assertTrue(TalkWords.whereIsIt("Where's my order?") && TalkWords.whereIsIt("is my delivery coming") && !TalkWords.whereIsIt("I want to order a sword"));
        assertTrue(TalkWords.sendIt("Yes, send it") && TalkWords.sendIt("go on then") && TalkWords.sendIt("that's fine") && !TalkWords.sendIt("how are you"));
    }

    @Test
    void howMany() {
        Object[][] all = { { "32 oak logs", 32 }, { "a cake", 1 }, { "an iron sword", 1 }, { "two stacks of cobblestone", 128 }, { "a stack of stone", 64 }, { "half a stack of planks", 32 }, { "a dozen eggs", 12 }, { "six beds", 6 },
            { "a couple of buckets", 2 }, { "some torches", 16 }, { "a few torches", 16 }, { "bread", 16 }, { "2 dozen eggs", 24 } };
        for (Object[] a : all) assertEquals(a[1], TalkWords.howMany((String) a[0], 16), (String) a[0]);
    }

    /** What is in their hand, for somebody else: one of it, or the lot. */
    @Test
    void forSomebodyElse() {
        for (String s : new String[]{ "Give this to Ada", "could you take this to Ada for me", "bring it over to Ada", "give Ada this", "please hand this flower to Ada" })
            assertEquals(new TalkWords.Message(TalkWords.Word.GIFT, "one"), TalkWords.message(s, "Ada"), s);
        for (String s : new String[]{ "give these to Ada", "take all of this to Ada", "Give Ada these from me" })
            assertEquals(new TalkWords.Message(TalkWords.Word.GIFT, "all"), TalkWords.message(s, "Ada"), s);
        assertEquals(TalkWords.Word.LOVE, TalkWords.message("give Ada my love", "Ada").word());
        assertNull(TalkWords.message("give me that", "Ada"));
    }

    @Test
    void aStraightAnswer() {
        for (String y : new String[]{ "Yes", "Go on, tell Ada", "Go and say sorry", "Go for it", "do it", "ask her", "You should say something", "I would", "Yes, take it" }) assertEquals(1, TalkWords.yesNo(y, "Ada"), y);
        for (String n : new String[]{ "No", "No, leave it be", "No, stay where you are", "don't", "I wouldn't", "Leave it", "Best not", "Don't tell Ada" }) assertEquals(-1, TalkWords.yesNo(n, "Ada"), n);
        for (String o : new String[]{ "What are your plans?", "I don't know", "Tell Bram I said hello", "Where is Ada?", "Any news?", "", "I'm not sure" }) assertEquals(0, TalkWords.yesNo(o, "Ada"), o);
    }
}
