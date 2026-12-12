package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import java.util.Arrays;
import java.util.TimeZone;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Every campaign function by prompt: the brain's answer becomes the action, with no screen to fill in. */
@RunWith(RobolectricTestRunner.class)
public class CampaignCommandTest {
    private static Campaign running(String id, String name) throws Exception {
        Campaign c = new Campaign();
        c.id = id;
        c.name = name;
        c.status = Campaign.Status.ACTIVE;
        c.startAt = System.currentTimeMillis();
        for (int i = 0; i < 3; i++) {
            Campaign.Item it = new Campaign.Item();
            it.id = id + "-" + i;
            it.network = "facebook";
            it.account = "fb";
            it.text = "Post " + i;
            it.at = System.currentTimeMillis() + (i + 1) * 3_600_000L;
            c.items.add(it);
        }
        return c;
    }

    @Test
    public void theStudioHoldsMovesAndChangesSettingsByPrompt() throws Exception {
        Campaign c = running("s", "Cakes");
        String reply = "{\"reply\":\"Done.\",\"hold\":[1],\"move\":[{\"n\":2,\"day\":3,\"time\":\"19:00\"}],"
                + "\"settings\":{\"replyMode\":\"ask\",\"botMode\":\"off\",\"goalTarget\":40,\"goalKind\":\"customers\",\"autoPitch\":true},"
                + "\"brief\":{\"facts\":\"Cakes from ₦25,000\"}}";
        StudioEdit.Done d = StudioEdit.apply(c, reply, java.util.Collections.<CampaignPlanner.Seat>emptyList(), TimeZone.getDefault());
        assertEquals(1, d.held);
        assertTrue(ContentCalendar.held(c.items.get(0)));
        assertEquals(1, d.moved);
        assertEquals("ask", c.replyMode);
        assertEquals("off", c.botMode);
        assertEquals(40, c.goalTarget);
        assertEquals("customers", c.goalKind);
        assertTrue(c.autoPitch);
        assertEquals("Cakes from ₦25,000", c.brief.facts);
        // the held post is still listed, so it can be let go by its number
        StudioEdit.Done back = StudioEdit.apply(c, "{\"letgo\":[1]}", java.util.Collections.<CampaignPlanner.Seat>emptyList(),
                TimeZone.getDefault());
        assertEquals(1, back.letGo);
        assertEquals(Campaign.State.PLANNED, c.items.get(0).state);
    }

    @Test
    public void approvingIsOnlyForAPlanWaiting() {
        Campaign c = new Campaign();
        c.status = Campaign.Status.DRAFT;
        assertTrue(!StudioEdit.apply(c, "{\"approve\":true}", java.util.Collections.<CampaignPlanner.Seat>emptyList(),
                TimeZone.getDefault()).approve); // nothing planned yet
        Campaign.Item it = new Campaign.Item();
        it.id = "x";
        c.items.add(it);
        assertTrue(StudioEdit.apply(c, "{\"approve\":true}", java.util.Collections.<CampaignPlanner.Seat>emptyList(),
                TimeZone.getDefault()).approve);
    }

    @Test
    public void reportsSavesABusinessAndPicksTheOnlyCampaign() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Campaign c = running("r", "Cakes week");
        CampaignRunner.store(app).put(c);
        String said = CampaignCommand.run(app, "how are my campaigns doing?",
                (system, prompt, tokens) -> "{\"reply\":\"Here's how they're doing.\",\"do\":\"list\"}");
        assertTrue(said, said.contains("Cakes week") && said.contains("running"));
        assertEquals("r", CampaignCommand.pick(Arrays.asList(c), "").id);
        assertNull(CampaignCommand.pick(Arrays.asList(c, running("r2", "Other")), ""));

        String saved = CampaignCommand.run(app, "remember my bakery",
                (system, prompt, tokens) -> "{\"do\":\"brand\",\"brand\":{\"name\":\"Ada's Bakery\",\"about\":\"custom cakes in Lekki\","
                        + "\"facts\":\"Cakes from ₦25,000\"}}");
        assertTrue(saved, saved.startsWith("Saved Ada's Bakery"));
        Brand b = CampaignRunner.brands(app).all().get(0);
        assertEquals("Cakes from ₦25,000", b.facts);
        CampaignRunner.brands(app).remove(b.id);
        CampaignRunner.store(app).remove("r");
    }

    @Test
    public void aNewCampaignNeedsAnAccountAndIsNeverInvented() {
        Context app = RuntimeEnvironment.getApplication();
        String said = CampaignCommand.run(app, "a week of posts for my bakery",
                (system, prompt, tokens) -> "{\"do\":\"new\",\"brief\":{\"business\":\"Ada's Bakery\",\"networks\":[\"facebook\"]}}");
        assertTrue(said, said.contains("no account to post from"));
        String none = CampaignCommand.run(app, "start a campaign", (system, prompt, tokens) -> "{\"do\":\"new\",\"brief\":{}}");
        assertTrue(none, none.contains("what the business is"));
        assertNotNull(CampaignCommand.run(app, "x", null));
    }

    @Test
    public void aChatDraftKeepsTheNameTheHoursAndTheTags() {
        Campaign c = new Campaign();
        c.startAt = System.currentTimeMillis();
        java.util.Map<String, Object> brief = new java.util.LinkedHashMap<String, Object>();
        brief.put("name", "Ada's week");
        brief.put("postFrom", "17:00");
        brief.put("postTo", "21:00");
        brief.put("hashtags", "#LagosCakes cakes");
        CampaignCommand.fromChat(c, brief);
        assertTrue(c.nameSet);
        assertEquals("Ada's week", c.name);
        assertEquals(17 * 60, c.postFrom);
        assertEquals(21 * 60, c.postTo);
        assertTrue(CampaignPlanner.inWindow(c.startAt, java.util.TimeZone.getDefault(), c.postFrom, c.postTo));
        assertEquals("#LagosCakes #cakes", c.brief.hashtags);

        Campaign spoken = new Campaign();
        spoken.startAt = c.startAt;
        CampaignCommand.fromChat(spoken, new java.util.LinkedHashMap<String, Object>(), "post between 5 and 9");
        assertEquals(17 * 60, spoken.postFrom);
        assertEquals(21 * 60, spoken.postTo);
        assertNull("a count is not hours", CampaignCommand.hoursIn("a week of 3 to 5 posts a day for my bakery"));
        assertNull(CampaignCommand.hoursIn("run it 5-7 days"));
        Campaign evening = new Campaign();
        evening.startAt = c.startAt;
        java.util.Map<String, Object> five = new java.util.LinkedHashMap<String, Object>();
        five.put("postFrom", "5pm");
        five.put("postTo", "9pm");
        CampaignCommand.fromChat(evening, five, "evenings only");
        assertEquals(17 * 60, evening.postFrom);
        assertEquals(21 * 60, evening.postTo);
        // the model left the name and the tags out of its JSON: what the owner said still names and tags it
        Campaign named = new Campaign();
        named.startAt = c.startAt;
        CampaignCommand.fromChat(named, new java.util.LinkedHashMap<String, Object>(),
                "Start a campaign for my bakery, call it Harmattan Sale, with #LagosCakes and #Jollof");
        assertEquals("Harmattan Sale", named.name);
        assertTrue(named.nameSet);
        assertEquals("#LagosCakes #Jollof", named.brief.hashtags);
        assertEquals("Jollof Week", CampaignCommand.nameIn("a campaign named \"Jollof Week\" for December"));
        assertEquals("", CampaignCommand.nameIn("plan a campaign for my shop"));

        String prompt = CampaignCommand.prompt(new java.util.ArrayList<Campaign>(), new java.util.ArrayList<Brand>(),
                new java.util.ArrayList<String>(), new java.util.ArrayList<String>(), "plan it", 0,
                "Owner: call it Ada's week, evenings only");
        assertTrue(prompt, prompt.contains("call it Ada's week"));
        assertTrue(CampaignCommand.useSent("use", "go", true));
        assertTrue(CampaignCommand.useSent("", "put my photos on it", true));
        assertTrue(!CampaignCommand.useSent("generate", "draw pictures of cakes", true));
        assertTrue(!CampaignCommand.useSent("", "draw pictures of cakes", true));
        assertTrue(CampaignCommand.useSent("", "make a campaign with my photos", true));
        assertTrue(!CampaignCommand.useSent("", "a week of posts", true));
        java.util.List<String> talk = java.util.Arrays.asList("Owner: " + pad('a', 900), "Ibiko: " + pad('b', 900),
                "Owner: call it Ada's week");
        String kept = CampaignCommand.keepLatest(talk, 1600);
        assertTrue(kept, kept.endsWith("call it Ada's week") && !kept.contains("Owner: " + pad('a', 20)));
    }

    private static String pad(char c, int n) {
        char[] a = new char[n];
        java.util.Arrays.fill(a, c);
        return new String(a);
    }

    @Test
    public void adsByPromptAreSavedWithAmountsAndPayLinksAndMarkedLive() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Campaign c = running("ad", "Cakes week");
        CampaignRunner.store(app).put(c);
        CampaignPlanner.Brain brain = (system, prompt, tokens) -> system.equals(AdPlan.SYSTEM)
                ? "{\"ads\":[{\"network\":\"META\",\"headlines\":[\"Cakes for every party\"],\"text\":\"Order today.\","
                        + "\"audience\":\"Lagos, 25-45\"}]}"
                : "{\"do\":\"ads\",\"ads\":{\"budget\":70000,\"currency\":\"NGN\",\"days\":7,\"networks\":[\"META\"]}}";
        String said = CampaignCommand.run(app, "run facebook ads for 70k for a week", brain);
        assertTrue(said, said.contains("\u20A670,000") && said.contains("\u20A610,000 a day"));
        assertTrue(said, said.contains("Pay and start: " + AdPlan.Network.META.billing));
        assertTrue(CampaignRunner.store(app).get("ad").ads.contains("waiting for payment"));

        String live = CampaignCommand.run(app, "the facebook ads are live",
                (system, prompt, tokens) -> "{\"do\":\"ads\",\"ads\":{\"launched\":[\"META\"]}}");
        assertTrue(live, live.contains("Marked live: Meta") || live.contains("Marked live"));
        assertTrue(CampaignRunner.store(app).get("ad").ads.contains("\"live\""));
        CampaignRunner.store(app).remove("ad");
    }

    @Test
    public void picturesSentInChatGoOnTheCampaign() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Campaign c = running("pic", "Cakes week");
        CampaignRunner.store(app).put(c);
        java.io.File f = new java.io.File(app.getCacheDir(), "cake.png");
        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
            bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
        String said = CampaignCommand.run(app, "use these pictures for the campaign",
                (system, prompt, tokens) -> "{\"do\":\"change\",\"images\":\"use\"}", Arrays.asList(f.getPath()));
        assertNotNull(said);
        assertTrue(said, said.contains("1 picture added"));
        CampaignRunner.store(app).remove("pic");
    }

    @Test
    public void competitorsAreCheckedAndKeptForTheNextPlan() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Brand b = new Brand();
        b.name = "Ada's Bakery";
        b.about = "custom cakes in Lekki";
        b.competitors = "Cake House, Sweet Lagos";
        CampaignRunner.brands(app).put(b);
        CampaignCommand.Search before = CampaignCommand.search;
        java.util.List<String> asked = new java.util.ArrayList<String>();
        CampaignCommand.search = (ctx, q) -> {
            asked.add(q);
            return q + ": birthday cakes from 30,000, 120 likes";
        };
        try {
            String said = CampaignCommand.run(app, "what are my competitors posting?", (system, prompt, tokens) ->
                    system.equals(CampaignCommand.RIVALS_SYSTEM) ? "They post birthday cakes. Stand apart with same-day delivery."
                            : "{\"do\":\"rivals\",\"brand\":{\"id\":\"" + b.id + "\"}}");
            assertEquals(Arrays.asList("Cake House", "Sweet Lagos"), asked);
            assertTrue(said, said.contains("same-day delivery") && said.contains("Saved on Ada's Bakery"));
            Brand kept = CampaignRunner.brands(app).get(b.id);
            assertTrue(kept.watch.contains("same-day delivery"));
            Campaign.Brief brief = new Campaign.Brief();
            kept.into(brief);
            assertTrue(brief.words().contains("same-day delivery"));
        } finally {
            CampaignCommand.search = before;
            CampaignRunner.brands(app).remove(b.id);
        }
    }

    @Test
    public void onlySignedInNetworksAreShared() {
        java.util.Set<ai.ibiko.social.Platform> in = new java.util.HashSet<ai.ibiko.social.Platform>(
                Arrays.asList(ai.ibiko.social.Platform.REDDIT, ai.ibiko.social.Platform.FACEBOOK));
        assertEquals(Arrays.asList("reddit"), CampaignCommand.shareable(in, "plan a campaign for my bakery"));
        assertEquals("named, so asked for", Arrays.asList("reddit", "linkedin"),
                CampaignCommand.shareable(in, "post on LinkedIn too"));
        assertTrue(CampaignCommand.shareable(new java.util.HashSet<ai.ibiko.social.Platform>(), "a campaign").isEmpty());
        java.util.Set<String> apps = new java.util.HashSet<String>(Arrays.asList("whatsapp", "telegram"));
        assertEquals("the share apps on the phone count too", Arrays.asList("reddit", "telegram", "whatsapp"),
                CampaignCommand.shareable(in, apps, "a campaign"));
        assertEquals(Arrays.asList("whatsapp"), CampaignCommand.shareable(new java.util.HashSet<ai.ibiko.social.Platform>(),
                new java.util.HashSet<String>(), "post it on my WhatsApp status"));
        assertEquals("WhatsApp Status", CampaignRunner.shown("whatsapp"));
        assertEquals(600, CampaignPlanner.maxChars("whatsapp"));
    }

    @Test
    public void aSongSentInChatBecomesTheVideosMusic() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Campaign c = running("song", "Cakes week");
        CampaignRunner.store(app).put(c);
        java.io.File f = new java.io.File(app.getCacheDir(), "jingle.mp3");
        java.nio.file.Files.write(f.toPath(), new byte[] {1, 2, 3});
        String said = CampaignCommand.run(app, "use my song for the videos",
                (system, prompt, tokens) -> "{\"do\":\"change\",\"music\":\"own\"}", Arrays.asList(f.getPath()));
        assertTrue(said, said.contains("your song"));
        Campaign now = CampaignRunner.store(app).get("song");
        assertEquals(ClipMusic.OWN, now.music);
        assertTrue("kept with the campaign", new java.io.File(now.song).isFile());
        assertTrue("videos on", now.clips);
        assertEquals("not a picture", 0, now.media.size());
        String calm = CampaignCommand.run(app, "make the music calm",
                (system, prompt, tokens) -> "{\"do\":\"change\",\"music\":\"calm\"}");
        assertTrue(calm, calm.contains("calm"));
        assertEquals(ClipMusic.CALM, CampaignRunner.store(app).get("song").music);
        String other = CampaignCommand.run(app, "how are they doing",
                (system, prompt, tokens) -> "{\"do\":\"change\",\"music\":\"upbeat|calm|own|none\",\"instruction\":\"\"}");
        assertNotNull(other);
        assertEquals("an echoed template changes nothing", ClipMusic.CALM, CampaignRunner.store(app).get("song").music);
        CampaignRunner.store(app).remove("song");
    }
}
