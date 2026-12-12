package ai.ibiko.suit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import ai.ibiko.ibiko1.cognition.Reasoning;
import org.junit.Test;

public class ArithmeticAuditTest {
    @Test
    public void bracketsAreNotPutRight() {
        assertTrue(Reasoning.checkWorking("3 * (4 + 5) = 27").isEmpty());
        assertTrue(Reasoning.checkWorking("(2 + 3) * 4 = 20").isEmpty());
        assertEquals("3 * (4 + 5) = 27", Reasoning.repairWorking("3 * (4 + 5) = 27"));
        assertEquals(1, Reasoning.checkWorking("2 + 3 = 6").size()); // still checks plain working
    }

    @Test
    public void spacedDigitsAreNotOneNumber() {
        assertNull(Arithmetic.eval("1 2 3 4"));
        assertEquals("27", Arithmetic.show(Arithmetic.eval("3 * (4 + 5)")));
    }

    @Test
    public void factorials() {
        assertEquals("5!", Arithmetic.asked("what is 5!"));
        assertEquals("120", Arithmetic.show(Arithmetic.eval("5!")));
        assertEquals("120", Arithmetic.show(Arithmetic.eval("5 factorial")));
        assertEquals("720", Arithmetic.show(Arithmetic.eval("factorial of 6")));
    }

    @Test
    public void divideByZeroIsSaid() {
        assertEquals("1/0", Arithmetic.asked("what is 1/0?"));
        assertTrue(Arithmetic.undefined("1/0").startsWith("undefined"));
        assertTrue(Arithmetic.undefined("sqrt -4").startsWith("not a real number"));
        assertNull(Arithmetic.undefined("2+2"));
    }

    @Test
    public void bigResultsAreExactOrMarked() {
        assertTrue(Arithmetic.show(Arithmetic.eval("123456789012345678901234567890 * 987654321098765432109876543210")).startsWith("about 1.219"));
        assertEquals("1219326311370217952237463801111263526900",
                Arithmetic.show(Arithmetic.eval("12345678901234567890 * 98765432109876543210")));
        assertTrue(Arithmetic.show(Arithmetic.eval("1/3")).startsWith("about 0.333"));
    }

    @Test
    public void deepBracketsDoNotCrash() {
        String deep = new String(new char[3000]).replace("\0", "(") + "x";
        assertNull(ai.ibiko.ibiko1.formulas.Algebra.reply("expand " + deep));
        assertNull(ai.ibiko.ibiko1.formulas.Calculus.reply("differentiate " + deep));
    }

    @Test
    public void moneySums() {
        assertEquals("₦6,000", Comprehension.of("what is ₦2,000 x 3").mathValue);
        assertEquals("₦7,500", Comprehension.of("N5,000 + N2,500").mathValue);
        assertEquals("$12.50", Comprehension.of("what's $25 / 2").mathValue);
        assertEquals("27", Comprehension.of("what is 3 * (4 + 5)").mathValue);
    }

    @Test
    public void nothingIsBelowAbsoluteZero() {
        assertTrue(ai.ibiko.ibiko1.Everyday.answer("convert -5 kelvin to celsius").contains("absolute zero"));
        assertTrue(ai.ibiko.ibiko1.Everyday.answer("convert -300 celsius to kelvin").contains("absolute zero"));
        assertTrue(ai.ibiko.ibiko1.Everyday.answer("convert 100 celsius to fahrenheit").contains("212"));
    }

    @Test
    public void functions() {
        assertEquals("2", Arithmetic.show(Arithmetic.eval("log 100")));
        assertEquals("0.5", Arithmetic.show(Arithmetic.eval("sin 30")));
        assertEquals("0", Arithmetic.show(Arithmetic.eval("cos 90")));
        assertEquals("1", Arithmetic.show(Arithmetic.eval("tan 45°")));
        assertEquals("1", Arithmetic.show(Arithmetic.eval("ln(2.718281828459045)")));
        assertEquals("3", Arithmetic.show(Arithmetic.eval("log of 1000")));
        assertEquals("log 100", Arithmetic.asked("what is log 100?"));
        assertTrue(Arithmetic.undefined("log 0").startsWith("undefined"));
        assertTrue(Arithmetic.undefined("tan 90").startsWith("undefined"));
    }

    @Test
    public void shoppingSums() {
        String r = ai.ibiko.ibiko1.formulas.WordProblems.reply("3 bags of rice at 45000 naira each");
        assertTrue(r, r.contains("₦135,000"));
        r = ai.ibiko.ibiko1.formulas.WordProblems.reply("I bought 3 bags of rice at ₦45,000 each and 2 tins of milk at ₦800 each. I paid ₦150,000, what is my change?");
        assertTrue(r, r.contains("₦136,600") && r.contains("₦13,400"));
        assertNull(ai.ibiko.ibiko1.formulas.WordProblems.reply("I lived there for 5 years at 10% interest"));
        String p = ai.ibiko.ibiko1.formulas.WordProblems.reply("I bought a phone for 50000 naira and sold it for 65000. How much profit did I make?");
        assertTrue(String.valueOf(p), p == null || p.contains("15,000"));
    }
}
