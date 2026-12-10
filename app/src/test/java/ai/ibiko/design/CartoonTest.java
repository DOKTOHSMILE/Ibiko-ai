package ai.ibiko.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import ai.ibiko.chat.SlashPrompts;
import ai.ibiko.llm.BrainOrder;
import org.junit.Test;

public class CartoonTest {
    @Test
    public void cartoonsAndCartoonVideosAreRecognised() {
        assertTrue(Cartoon.asked("Draw a 2D cartoon of a fox"));
        assertFalse(Cartoon.video("Draw a 2D cartoon of a fox"));
        assertTrue(Cartoon.video("Make a 2D cartoon video of a fox saving money"));
        assertTrue(Cartoon.video("create an animated clip about our bakery"));
        assertFalse(Cartoon.asked("a photo of a sunset"));
        assertFalse(Cartoon.video("make a video campaign for my shop"));
        for (String ask : new String[]{"Draw a 2D cartoon of a fox", "Make a 2D cartoon video of a fox",
                "make an animated video of a dog learning to swim", "Generate a cartoon of a chef"}) {
            assertEquals(ask, BrainOrder.Kind.IMAGE, BrainOrder.decide(ask, null).kind);
        }
        assertTrue(HtmlDraw.brief("a 2D cartoon of a fox", null).contains(Cartoon.STYLE));
        assertFalse(HtmlDraw.brief("a logo for a bakery", null).contains(Cartoon.STYLE));
    }

    @Test
    public void theStoryboardKeepsItsCastAndScenes() {
        Cartoon.Story s = Cartoon.story("Sure!\nCAST: Finn, a small orange fox in a green scarf\n"
                + "1. SCENE: Finn finds a coin in the park | Finn found a shiny coin.\n"
                + "SCENE 2: Finn puts it in a jar at home | He saves it instead of spending it.\n"
                + "**SCENE 3:** The jar is full, Finn smiles | Small savings grow.", "a fox saving money");
        assertEquals("Finn, a small orange fox in a green scarf", s.cast);
        assertEquals(3, s.scenes.size());
        assertEquals("Finn puts it in a jar at home", s.scenes.get(1));
        assertEquals("Small savings grow.", s.lines.get(2));
        assertTrue(Cartoon.scene(s, 0).contains("green scarf"));
        assertTrue(Cartoon.scene(s, 0).contains("scene 1 of 3"));
        Cartoon.Story none = Cartoon.story("I can't do that.", "a fox");
        assertEquals(1, none.scenes.size());
        assertEquals("a fox", none.lines.get(0));
    }

    @Test
    public void slashShowsThePromptsAndNarrowsThem() {
        assertEquals(SlashPrompts.ALL.size(), SlashPrompts.match("/").size());
        assertTrue(SlashPrompts.match("hello /").isEmpty());
        assertTrue(SlashPrompts.match("/leads").stream().anyMatch(e -> "/leads".equals(e.prompt) && e.screen == null && !e.needsMore()));
        assertTrue(SlashPrompts.match("/cartoon video").stream().allMatch(e -> e.name.toLowerCase().contains("cartoon")));
        assertFalse(SlashPrompts.match("/cartoon video").isEmpty());
        assertTrue(SlashPrompts.match("/zzzz").isEmpty());
        for (SlashPrompts.Entry e : SlashPrompts.ALL) {
            assertTrue(e.name, e.screen != null || !e.prompt.isEmpty());
        }
        // the creating prompts, once finished, are understood as pictures to make
        for (SlashPrompts.Entry e : SlashPrompts.match("/create")) {
            assertEquals(e.prompt, BrainOrder.Kind.IMAGE, BrainOrder.decide(e.prompt + "a fox", null).kind);
        }
    }
}
