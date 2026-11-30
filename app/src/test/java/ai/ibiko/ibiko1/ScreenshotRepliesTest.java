package ai.ibiko.ibiko1;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The replies from the 30 November screenshot: web text cleaned, adult text never shown, and the three questions read right. */
public class ScreenshotRepliesTest {
    @Test
    public void webTextIsCleanedAndBrokenPiecesLeftOut() {
        String research = "Web results for how do i cook spaghetti\n[1] Spaghetti — https://en.wikipedia.org/wiki/Spaghetti\n"
                + "A spaghetti scoop Stainless steel spaghetti tongs In Italy, spaghetti is generally cooked al dente (lit. "
                + "Instead of being boiled, the spaghetti is cooked directly in the pan (traditionally. Spaghetti squash can be cooked"
                + " by baking, boiling, steaming, air frying, or microwaving.[citation needed] Once cooked, the flesh.\n"
                + "To cook spaghetti, boil it in plenty of salted water for about ten minutes, stirring now and then, then drain it.[2]";
        ResearchAnswer r = ResearchAnswer.from("How do I cook spaghetti?", research);
        assertNotNull(r);
        String said = r.text;
        System.out.println("CLEANED: " + said);
        assertFalse(said, said.contains("[citation needed]") || said.contains("[2]") || said.contains("(lit.") || said.contains("tongs In"));
        assertFalse(said, said.contains("Once cooked, the flesh."));
    }

    @Test
    public void adultTextNeverAnswersAnOrdinaryQuestion() {
        String research = "Web results\n[1] Fetish fashion — https://en.wikipedia.org/wiki/Fetish_fashion\n"
                + "Fetish fashion is a range of styles of clothing and fashion accessories derived from clothing fetish and dress-up.\n"
                + "[2] Clothes — https://en.wikipedia.org/wiki/Clothing\nClothing is items worn on the body, usually made of fabrics or textiles.";
        ResearchAnswer r = ResearchAnswer.from("What is clothing?", research);
        assertTrue(r == null || !r.text.toLowerCase().contains("fetish"));
    }

    @Test
    public void theThreeQuestionsAreReadRight() {
        String cook = SmallTalk.reply("Can you cook spaghetti?");
        assertTrue(cook, cook != null && cook.startsWith("I can't cook spaghetti myself") && cook.contains("how do I cook spaghetti"));
        String clothes = SmallTalk.reply("How about clothes, what can you do about it?");
        assertTrue(clothes, clothes != null && clothes.startsWith("With clothes, I can help"));
        String money = SmallTalk.reply("I want to buy a car\nHow do I make money?");
        assertTrue(money, money != null && money.startsWith("Here are practical ways to make more money") && money.contains("For the car"));
        assertTrue(SmallTalk.reply("How do I make money?").contains("scams"));
        // not taken for these
        assertNull(SmallTalk.reply("Can you clean my code?"));
        assertNull(SmallTalk.reply("How can I get money from my bank account?"));
        assertNull(SmallTalk.reply("What is the capital of Ghana?"));
    }
}
