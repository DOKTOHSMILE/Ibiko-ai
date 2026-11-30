package ai.ibiko.llm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class InterpreterTest {
    @Test
    public void englishGoesStraightThrough() {
        String[] english = {"What is the capital of Ghana?", "Please add a comment to this code", "Make a plan for my shop",
                "go and fit the new door, then come back", "I am done", "hello", "Write a poem about the sea",
                "explain the la la land film", "We go to church on Sunday", "I no longer need it", "How far is Lagos from Abuja?", "e.g. the pour over coffee", "```\nje suis\n``` what does this print?"};
        for (String e : english) {
            assertNull(e, Interpreter.language(e));
        }
    }

    @Test
    public void pidginIsNotTranslated() {
        // Ibiko speaks standard English only: a Pidgin message goes to the model as it is, and the reply stays English
        for (String p : new String[]{"Wetin be the capital of Ghana?", "Abeg help me write letter to my landlord", "Wahala dey o"}) {
            assertNull(p, Interpreter.language(p));
        }
    }

    @Test
    public void yorubaAndFrenchAreRecognised() {
        assertEquals(Interpreter.Language.YORUBA, Interpreter.language("Bawo ni, ṣe dáadáa ni?"));
        assertEquals(Interpreter.Language.YORUBA, Interpreter.language("Kini oruko re?"));
        assertEquals(Interpreter.Language.YORUBA, Interpreter.language("Ẹ káàrọ̀, mo fẹ́ jẹun"));
        assertEquals(Interpreter.Language.FRENCH, Interpreter.language("Bonjour, comment ça va ?"));
        assertEquals(Interpreter.Language.FRENCH, Interpreter.language("Je veux apprendre à coder une application"));
        assertEquals(Interpreter.Language.FRENCH, Interpreter.language("Pourquoi le ciel est bleu ?"));
    }

    @Test
    public void hausaAndIgboAreRecognisedConservatively() {
        assertEquals(Interpreter.Language.HAUSA, Interpreter.language("Sannu, yaya kake? Ina lafiya, na gode."));
        assertEquals(Interpreter.Language.HAUSA, Interpreter.language("Don Allah, menene wannan?"));
        assertEquals(Interpreter.Language.IGBO, Interpreter.language("Kedu? Biko, nyere m aka. Daalụ."));
        assertEquals(Interpreter.Language.IGBO, Interpreter.language("Kedu ka ọ dị?"));
        assertNull("a single ambiguous short token should not override English", Interpreter.language("Biko"));
        assertNull("an isolated loan/name token in English is not enough", Interpreter.language("The biko feature is useful"));
    }

    @Test
    public void hausaAndIgboTranslationPromptsNameTheRightLanguage() {
        assertTrue(Interpreter.toEnglishPrompt(Interpreter.Language.HAUSA, "Sannu").contains("from Hausa"));
        assertTrue(Interpreter.fromEnglishPrompt(Interpreter.Language.IGBO, false).contains("standard Igbo"));
        assertTrue(Interpreter.clean("Igbo: Ndewo").equals("Ndewo"));
    }

    @Test
    public void translatesInAndBackKeepingCode() {
        final List<String> systems = new ArrayList<String>();
        Interpreter.Brain brain = (system, text, max) -> {
            systems.add(system);
            if (system.contains("into clear, natural English")) {
                return "<think>hmm</think>Translation: \"What is the capital of Ghana?\"";
            }
            // the model returns the placeholder untouched, as told
            return text.replace("Run", "Lancez").replace("The capital is Accra.", "La capitale est Accra.");
        };
        assertEquals("What is the capital of Ghana?",
                Interpreter.toEnglish(brain, Interpreter.Language.FRENCH, "Quelle est la capitale du Ghana ?"));
        String reply = "The capital is Accra. Run ```\nls -la\n``` and see https://example.com/a.";
        String back = Interpreter.fromEnglish(brain, Interpreter.Language.FRENCH, reply);
        assertEquals("La capitale est Accra. Lancez ```\nls -la\n``` and see https://example.com/a.", back);
        assertTrue(systems.get(1).contains("French"));
    }

    @Test
    public void aBadTranslationFallsBack() {
        // answered instead of translating: far too long
        Interpreter.Brain chatty = (s, t, m) -> "Sure! " + "This is a long answer. ".repeat(40);
        assertNull(Interpreter.toEnglish(chatty, Interpreter.Language.FRENCH, "Bonjour"));
        // lost the code block
        Interpreter.Brain lossy = (s, t, m) -> "Lancez la commande";
        assertNull(Interpreter.fromEnglish(lossy, Interpreter.Language.FRENCH, "Run `ls` now"));
        // gave the English back
        assertNull(Interpreter.fromEnglish((s, t, m) -> t + ".", Interpreter.Language.FRENCH, "The food is ready"));
        // failed
        assertNull(Interpreter.fromEnglish((s, t, m) -> null, Interpreter.Language.YORUBA, "Hello"));
    }

    @Test
    public void protectAndRestore() {
        List<String> kept = new ArrayList<String>();
        String p = Interpreter.protect("a `x` b https://e.com c", kept);
        assertEquals("a [[K1]] b [[K2]] c", p);
        assertEquals("a `x` b https://e.com c", Interpreter.restore(p, kept));
    }
}
