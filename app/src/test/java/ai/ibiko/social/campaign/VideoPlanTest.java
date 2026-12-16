package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The model directs the video as short scenes; the storyboard is checked and timed here. */
public class VideoPlanTest {
    static final String REPLY = "Here you go {\"title\":\"Own land\",\"concept\":\"A young couple finds their plot\",\"mood\":\"calm\","
            + "\"style\":\"golden hour, warm grade\",\"cta\":\"Book a site visit\",\"scenes\":["
            + "{\"seconds\":5,\"picture\":\"a couple walking green plots at golden hour\",\"camera\":\"push-in\",\"text\":\"Own land in Sapele\","
            + "\"motion\":\"rise\",\"voice\":\"Your own land in Sapele is closer than you think.\",\"transition\":\"fade\"},"
            + "{\"seconds\":5,\"picture\":\"a paved estate road\",\"camera\":\"orbit\",\"text\":\"Good road access and 20% off guaranteed\","
            + "\"motion\":\"spin\",\"voice\":\"Good road access.\",\"transition\":\"wipe\"},"
            + "{\"seconds\":5,\"picture\":\"\",\"camera\":\"rise\",\"text\":\"no picture\",\"voice\":\"\",\"transition\":\"cut\"},"
            + "{\"seconds\":5,\"picture\":\"the couple signing papers\",\"camera\":\"pan-left\",\"text\":\"Flexible payment plan for every family here now\","
            + "\"motion\":\"type\",\"voice\":\"Pay in a way that suits you.\",\"transition\":\"slide\"},"
            + "{\"seconds\":5,\"picture\":\"too many\",\"camera\":\"rise\",\"text\":\"\",\"voice\":\"\",\"transition\":\"fade\"}]}";

    @Test
    public void theStoryboardIsCheckedAndEndsOnTheBrandsCard() {
        Campaign.Brief b = AdPosterTest.land().brief;
        VideoPlan p = VideoPlan.of(REPLY, b, 20, VideoPlan.FORMATS[0]);
        assertEquals(1080, p.width);
        assertEquals(1920, p.height);
        assertEquals("calm", p.mood);
        assertEquals("a scene without a picture is dropped, and the 15 seconds before the card are full", 4, p.scenes.size());
        assertEquals("push-in", p.scenes.get(0).camera);
        assertFalse("an unknown camera move becomes a known one", "orbit".equals(p.scenes.get(1).camera));
        assertTrue(java.util.Arrays.asList(VideoPlan.CAMERAS).contains(p.scenes.get(1).camera));
        assertEquals("fade", p.scenes.get(1).transition);
        assertFalse("a discount the business never gave is dropped", p.scenes.get(1).text.contains("20%"));
        assertEquals("at most six words on screen", 6, p.scenes.get(2).text.split(" ").length);
        VideoPlan.Scene end = p.scenes.get(3);
        assertTrue(end.endCard);
        assertEquals("Book a site visit", end.text);
        assertTrue(end.voice.contains(b.business));
        assertEquals(20, p.seconds());
        assertNull(VideoPlan.of("no plan here", b, 30, VideoPlan.FORMATS[0]));
    }

    @Test
    public void lengthAndFormatComeFromTheAsk() {
        assertEquals(30, VideoPlan.seconds("a video for my bakery"));
        assertEquals(15, VideoPlan.seconds("a 15 second ad"));
        assertEquals(60, VideoPlan.seconds("a 1 minute ad"));
        assertEquals(60, VideoPlan.seconds("a 2 minutes ad"));
        assertEquals(60, VideoPlan.seconds("a 1 min video, 2 mins max"));
        assertEquals(60, VideoPlan.seconds("a 90s ad"));
        assertEquals(1920, (int) (Integer) VideoPlan.format("for youtube")[1]);
        assertEquals(1920, (int) (Integer) VideoPlan.format("youtube shorts")[2]);
        assertEquals(1350, (int) (Integer) VideoPlan.format("an instagram feed video")[2]);
        assertEquals(1080, (int) (Integer) VideoPlan.format("square please")[2]);
    }

    @Test
    public void theTimelineFindsEachFramesSceneAndBlendsIntoTheNext() {
        VideoPlan p = VideoPlan.of(REPLY, AdPosterTest.land().brief, 20, VideoPlan.FORMATS[0]);
        float[] a = p.at(0);
        assertEquals(0, (int) a[0]);
        assertEquals(0f, a[3], 0f);
        a = p.at(5 * 30 - 3); // the last frames of scene one: the next fades in
        assertEquals(0, (int) a[0]);
        assertTrue(a[3] > 0.5f);
        assertEquals(1, (int) p.at(5 * 30)[0]);
        assertEquals("the end card blends into nothing", 0f, p.at(p.frames() - 1)[3], 0f);
        assertEquals(3, (int) p.at(p.frames() - 1)[0]);
        float[] start = VideoPlan.camera("push-in", 0), end = VideoPlan.camera("push-in", 1);
        assertTrue(end[0] > start[0]);
        assertTrue(VideoPlan.camera("pan-left", 0)[1] > VideoPlan.camera("pan-left", 1)[1]);
        assertEquals(0f, VideoPlan.textIn(0), 0f);
        assertEquals(1f, VideoPlan.textIn(2), 1e-4f);
        assertEquals(0, VideoPlan.typed("Hello", 0));
        assertEquals(5, VideoPlan.typed("Hello", 3));
    }

    @Test
    public void aSceneGrowsToFitItsVoice() {
        VideoPlan p = VideoPlan.of(REPLY, AdPosterTest.land().brief, 20, VideoPlan.FORMATS[0]);
        p.fit(new int[] {6200, 1000, 30_000, 0});
        assertEquals(7, p.scenes.get(0).seconds);
        assertEquals(5, p.scenes.get(1).seconds);
        assertEquals("never longer than the longest scene", 10, p.scenes.get(2).seconds);
        assertEquals(27_000, java.util.Arrays.stream(p.lengths()).sum());
    }

    @Test
    public void aPostWithoutAStoryboardGetsOneFromItsOwnWords() {
        Campaign c = AdPosterTest.land();
        Campaign.Item it = AdPosterTest.item(3);
        it.headline = "Own land in Sapele";
        it.line = "Flexible payment plan";
        it.text = "Your family deserves its own land. Plots sit by a good road. Visit https://x.y today! #Sapele";
        VideoPlan p = VideoPlan.from(c.brief, it, 2, VideoPlan.formatFor("tiktok"));
        assertEquals(3, p.scenes.size());
        assertEquals("Own land in Sapele", p.scenes.get(0).text);
        assertEquals("Flexible payment plan", p.scenes.get(1).text);
        assertEquals("Your family deserves its own land.", p.scenes.get(0).voice);
        assertTrue(p.scenes.get(2).endCard);
        assertEquals(1920, (int) (Integer) VideoPlan.formatFor("youtube")[1]);
        VideoPlan back = VideoPlan.read(p.json());
        assertEquals(p.json(), back.json());
        assertTrue(back.scenes.get(2).endCard);
        assertNull(VideoPlan.read(""));
        assertTrue(VideoPlan.askFor(c, it).contains("Own land in Sapele"));
    }

    @Test
    public void aDirectedStoryboardIsKeptWithThePost() {
        Campaign.Item it = AdPosterTest.item(2);
        it.story = VideoPlan.of(REPLY, AdPosterTest.land().brief, 20, VideoPlan.FORMATS[0]).json();
        Campaign.Item back = Campaign.Item.of(ai.ibiko.brain.MiniJson.parse(ai.ibiko.brain.MiniJson.write(it.json())));
        assertEquals(it.story, back.story);
    }

    @Test
    public void anEditedPostsStoryboardTakesItsNewWordsAndKeepsTheDirection() {
        Campaign c = AdPosterTest.land();
        Campaign.Item it = AdPosterTest.item(4);
        it.headline = "Own land in Sapele";
        it.line = "Flexible payment plan";
        it.text = "Your family deserves its own land. Plots sit by a good road.";
        VideoPlan directed = VideoPlan.of(REPLY, c.brief, 20, VideoPlan.FORMATS[0]);
        directed.of = VideoPlan.fingerprint(it);
        it.story = directed.json();
        assertEquals("unedited, the director's words stand", directed.json(), VideoPlan.forPost(c.brief, it, 1, VideoPlan.FORMATS[0]).json());

        it.headline = "Plots by the new road";
        it.text = "Build where the road now runs. Ask for a site visit.";
        VideoPlan p = VideoPlan.forPost(c.brief, it, 1, VideoPlan.FORMATS[0]);
        assertEquals(VideoPlan.fingerprint(it), p.of);
        assertEquals("Plots by the new road", p.scenes.get(0).text);
        assertEquals("Build where the road now runs.", p.scenes.get(0).voice);
        assertEquals("Ask for a site visit.", p.scenes.get(1).voice);
        assertEquals("", p.scenes.get(2).voice);
        assertEquals("the director's pictures and camera stay", directed.scenes.get(0).picture, p.scenes.get(0).picture);
        assertEquals(directed.scenes.get(1).camera, p.scenes.get(1).camera);
        assertTrue(p.scenes.get(3).endCard);
        assertEquals(directed.scenes.get(3).voice, p.scenes.get(3).voice);
        assertFalse(VideoPlan.fingerprint(it).equals(directed.of));
    }

    @Test
    public void theOwnerEditsTheScenes() {
        Campaign.Brief b = AdPosterTest.land().brief;
        VideoPlan p = VideoPlan.of(REPLY, b, 20, VideoPlan.FORMATS[0]);
        assertTrue(p.directed);
        assertEquals(3, p.editable());
        String second = p.scenes.get(1).picture;
        assertTrue(p.earlier(1));
        assertEquals(second, p.scenes.get(0).picture);
        assertFalse("the end card stays last", p.earlier(3));
        assertFalse(p.remove(3));
        assertTrue(p.duplicate(0));
        assertEquals(second, p.scenes.get(1).picture);
        assertEquals("", p.scenes.get(1).text);
        p.set(1, "text", "Plots with 50% off guaranteed", b);
        assertFalse("a promise the business never made is dropped", p.scenes.get(1).text.contains("50%"));
        p.set(1, "camera", "rise", b);
        assertEquals("rise", p.scenes.get(1).camera);
        p.set(1, "seconds", "30", b);
        assertEquals(10, p.scenes.get(1).seconds);
        p.set(4, "text", "Call us now", b);
        assertEquals("Call us now", p.cta);
        p.set(0, "picture", VideoPlan.OWN + "/photos/a.jpg", b);
        VideoPlan back = VideoPlan.read(p.json());
        assertEquals(p.json(), back.json());
        assertTrue(back.directed);
        assertFalse(VideoPlan.read(VideoPlan.from(b, AdPosterTest.item(5), 2, VideoPlan.FORMATS[0]).json()).directed);
        while (p.editable() > 1) {
            assertTrue(p.remove(0));
        }
        assertFalse("the last scene stays", p.remove(0));
    }

    @Test
    public void everySizeIsAskedForANewVideoOrTheLastOne() {
        assertTrue(VideoPlan.everySize("a 30 second ad for my bakery in every size"));
        assertTrue(VideoPlan.everySize("All formats please"));
        assertFalse(VideoPlan.everySize("a vertical ad for my bakery"));
        assertTrue(VideoPlan.onlySizes("save that in every size"));
        assertTrue(VideoPlan.onlySizes("Make the last video in all 4 formats"));
        assertFalse("a new subject is a new video", VideoPlan.onlySizes("a video for my bakery in every size"));
        assertFalse(VideoPlan.onlySizes("save that"));
    }

    @Test
    public void scenesCanListStepsAndBenefitsAndShowOnlyAGivenPrice() {
        Campaign.Brief b = AdPosterTest.land().brief;
        b.offer = "Plots of land for sale in Sapele, 100 by 50 for 2,500,000 naira";
        String reply = "{\"title\":\"Land\",\"cta\":\"Book a visit\",\"scenes\":["
                + "{\"picture\":\"a plot\",\"text\":\"How to buy\",\"layout\":\"steps\",\"items\":[\"Chat on WhatsApp\","
                + "\"Visit the plot\",\"Pay and get papers\",\"Fourth one\"]},"
                + "{\"picture\":\"a road\",\"text\":\"Why here\",\"layout\":\"benefits\",\"items\":[\"Near the main road\"]},"
                + "{\"picture\":\"a plot\",\"text\":\"100 by 50\",\"layout\":\"price\",\"price\":\"\u20a62,500,000\"},"
                + "{\"picture\":\"a plot\",\"text\":\"Cheap\",\"layout\":\"price\",\"price\":\"\u20a61,000,000\"}]}";
        VideoPlan p = VideoPlan.of(reply, b, 30, VideoPlan.FORMATS[0]);
        assertEquals("steps", p.scenes.get(0).layout);
        assertEquals(3, p.scenes.get(0).items.size());
        assertEquals("one benefit is not a list: the scene stays full", "full", p.scenes.get(1).layout);
        assertEquals("price", p.scenes.get(2).layout);
        assertEquals("\u20a62,500,000", p.scenes.get(2).price);
        assertEquals("a price the brief doesn't give is dropped", "full", p.scenes.get(3).layout);
        assertEquals("", p.scenes.get(3).price);
        VideoPlan kept = VideoPlan.read(p.json());
        assertEquals("steps", kept.scenes.get(0).layout);
        assertEquals("Visit the plot", kept.scenes.get(0).items.get(1));
        assertEquals("\u20a62,500,000", kept.scenes.get(2).price);
    }
}
