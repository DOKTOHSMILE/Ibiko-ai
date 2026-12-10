package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** The runner only acts on a running campaign's due posts, and says why a post couldn't go out. */
@RunWith(RobolectricTestRunner.class)
public class CampaignRunnerTest {
    private static Campaign campaign(String id, Campaign.Status status, long... at) {
        Campaign c = new Campaign();
        c.id = id;
        c.name = "Cakes";
        c.status = status;
        c.accounts.add("gone");
        for (int i = 0; i < at.length; i++) {
            Campaign.Item it = new Campaign.Item();
            it.id = id + "-" + i;
            it.account = "gone"; // an account that isn't on this phone
            it.network = "facebook";
            it.text = "Fresh cakes";
            it.at = at[i];
            c.items.add(it);
        }
        return c;
    }

    @Test
    public void postingOnScreenNeverDoublesAPostAndSaysWhyOneFailed() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        CampaignStore store = CampaignRunner.store(ctx);
        Campaign c = campaign("screen", Campaign.Status.ACTIVE, 1L, 2L);
        c.items.get(0).state = Campaign.State.POSTED;
        c.items.get(0).result = "Posted and checked";
        c.items.get(1).state = Campaign.State.FAILED;
        store.put(c);
        CampaignRunner.OnScreen out = CampaignRunner.postOnScreen(ctx, "screen", "screen-0", s -> { });
        assertTrue(out.said, !out.posted && out.said.startsWith("That post already went out"));
        CampaignRunner.OnScreen failed = CampaignRunner.postOnScreen(ctx, "screen", "screen-1", s -> { });
        assertTrue(failed.said, !failed.posted && failed.said.contains("account"));
        assertEquals("facebook", failed.network);
        assertTrue(!CampaignRunner.postOnScreen(ctx, "none", "x", s -> { }).posted);
    }

    @Test
    public void onlyARunningCampaignsDuePostsAreTouched() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        long now = 1_800_000_000_000L;
        CampaignStore store = CampaignRunner.store(ctx);
        store.put(campaign("run", Campaign.Status.ACTIVE, now - 1000, now + 3_600_000));
        store.put(campaign("held", Campaign.Status.PAUSED, now - 1000));
        CampaignRunner.run(ctx, now);
        Campaign run = CampaignRunner.store(ctx).get("run");
        // its account is gone: the campaign pauses once and the post waits, instead of every post failing in turn
        assertEquals(Campaign.State.PLANNED, run.items.get(0).state);
        assertTrue(run.items.get(0).result, run.items.get(0).result.contains("removed"));
        assertEquals("not due yet", Campaign.State.PLANNED, run.items.get(1).state);
        assertEquals(Campaign.Status.PAUSED, run.status);
        assertEquals("a paused campaign posts nothing", Campaign.State.PLANNED, CampaignRunner.store(ctx).get("held").items.get(0).state);
        CampaignRunner.run(ctx, now + 3_700_000);
        assertEquals("paused: still waiting", Campaign.State.PLANNED, CampaignRunner.store(ctx).get("run").items.get(1).state);
    }

    @Test
    public void postsFailingInARowAreCounted() {
        Campaign c = campaign("row", Campaign.Status.ACTIVE, 1000, 2000, 3000, 4000);
        c.items.get(0).state = Campaign.State.POSTED;
        for (int i = 1; i < 4; i++) {
            c.items.get(i).state = Campaign.State.FAILED;
        }
        assertEquals(3, CampaignRunner.failingInARow(c));
        c.items.get(3).state = Campaign.State.POSTED;
        assertEquals(0, CampaignRunner.failingInARow(c));
        assertEquals(0, CampaignRunner.failingInARow(null));
    }

    @Test
    public void anInstagramPostIsHandedToThePersonNotPosted() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        long now = 1_800_000_000_000L;
        Campaign c = campaign("ig", Campaign.Status.ACTIVE, now - 1000);
        Campaign.Item it = c.items.get(0);
        it.account = CampaignPlanner.HANDOFF + "instagram";
        it.network = "instagram";
        it.handoff = true;
        CampaignRunner.store(ctx).put(c);
        CampaignRunner.run(ctx, now);
        Campaign.Item after = CampaignRunner.store(ctx).get("ig").items.get(0);
        assertEquals(Campaign.State.POSTED, after.state);
        assertTrue(after.result, after.result.contains("Instagram") && after.result.contains("you tap Share"));
    }

    @Test
    public void whatAPostDidIsSavedIntoTheCampaignAsItIsNow() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        long now = 1_800_000_000_000L;
        Campaign c = campaign("merge", Campaign.Status.ACTIVE, now - 1000, now + 60_000);
        CampaignRunner.store(ctx).put(c);
        // the person edits the second post while the run (holding its own copy) posts the first
        Campaign edited = CampaignRunner.store(ctx).get("merge");
        edited.items.get(1).text = "Edited meanwhile";
        CampaignRunner.store(ctx).put(edited);
        Campaign.Item first = c.items.get(0);
        first.state = Campaign.State.POSTED;
        first.result = "Posted";
        CampaignRunner.keep(ctx, "merge", first);
        Campaign back = CampaignRunner.store(ctx).get("merge");
        assertEquals(Campaign.State.POSTED, back.items.get(0).state);
        assertEquals("the edit is kept", "Edited meanwhile", back.items.get(1).text);
    }

    /** A post the network's page wouldn't take is handed to the person, ready in the app; an account problem isn't. */
    @org.junit.Test
    public void aPageFailureIsHandedOverNotLost() {
        org.junit.Assert.assertTrue(CampaignRunner.handOver("I couldn't post on X myself: its composer didn't open."));
        org.junit.Assert.assertTrue(CampaignRunner.handOver("I couldn't post on Facebook myself: its composer didn't open."));
        org.junit.Assert.assertTrue(CampaignRunner.handOver("I couldn't attach the picture on Facebook, so I didn't post it."));
        org.junit.Assert.assertTrue(CampaignRunner.handOver("I couldn't post on X myself: its Post button stayed greyed out."));
        org.junit.Assert.assertFalse(CampaignRunner.handOver("Your X account is signed out here. Sign in again under Social accounts."));
        org.junit.Assert.assertFalse(CampaignRunner.handOver("Not posted: X allows 50 posts a day."));
    }

    @Test
    public void aRunKeepsThePhoneAwakeAndLetsGoAfter() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        new CampaignRunner().onReceive(ctx, new android.content.Intent(CampaignRunner.DUE));
        long end = System.currentTimeMillis() + 10_000;
        android.os.PowerManager.WakeLock w = null;
        while (System.currentTimeMillis() < end) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            w = org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock();
            if (w != null && !w.isHeld()) {
                break;
            }
            Thread.sleep(20);
        }
        assertTrue("the run took a wake lock", w != null);
        assertTrue("and let it go when done", !w.isHeld());
    }

    @Test
    public void theAiLineAndSharedAccounts() {
        Campaign a = campaign("a", Campaign.Status.ACTIVE, 1000), b = campaign("b", Campaign.Status.ACTIVE, 2000);
        assertEquals("Fresh cakes", CampaignRunner.labelled(a, "Fresh cakes"));
        a.aiLabel = true;
        String once = CampaignRunner.labelled(a, "Fresh cakes");
        assertTrue(once, once.endsWith(CampaignRunner.AI_LABEL));
        assertEquals("never twice", once, CampaignRunner.labelled(a, once));
        assertEquals(new java.util.HashSet<String>(java.util.Arrays.asList(b.items.get(0).account)),
                CampaignRunner.sharedAccounts(java.util.Arrays.asList(a, b), b));
        b.items.get(0).account = "someone-else";
        assertTrue(CampaignRunner.sharedAccounts(java.util.Arrays.asList(a, b), b).isEmpty());
    }

    @Test
    public void videoCampaignsTurnPicturesIntoAClip() throws Exception {
        Campaign a = campaign("v", Campaign.Status.ACTIVE, 1000);
        java.io.File dir = java.nio.file.Files.createTempDirectory("clip").toFile();
        java.io.File pic = new java.io.File(dir, "p.jpg"), vid = new java.io.File(dir, "v.mp4");
        java.nio.file.Files.write(pic.toPath(), new byte[] {1});
        java.nio.file.Files.write(vid.toPath(), new byte[] {1});
        java.util.List<java.io.File> pics = java.util.Arrays.asList(pic);
        assertFalse("off unless asked", CampaignRunner.clipWanted(a, pics));
        a.clips = true;
        assertTrue(CampaignRunner.clipWanted(a, pics));
        assertFalse("their own video goes as it is", CampaignRunner.clipWanted(a, java.util.Arrays.asList(pic, vid)));
        assertFalse("nothing to make it from", CampaignRunner.clipWanted(a, new java.util.ArrayList<java.io.File>()));
        assertTrue("kept with the campaign", Campaign.of(a.json()).clips);
        assertEquals(java.util.Arrays.asList(pic), ClipMaker.stills(java.util.Arrays.asList(pic, vid)));

        // timing: 2.8 s a picture at 30 fps, fading into the next in its last half second, the last one never fading
        assertEquals(168, ClipMaker.frames(2));
        assertEquals(ClipMaker.frames(4), ClipMaker.frames(9));
        float[] first = ClipMaker.at(0, 2), fading = ClipMaker.at(80, 2), last = ClipMaker.at(167, 2);
        assertEquals(0f, first[0], 0f);
        assertEquals(0f, first[2], 0f);
        assertTrue(fading[2] > 0f && fading[0] == 0f);
        assertEquals(1f, last[0], 0f);
        assertEquals(0f, last[2], 0f);
        assertTrue(ClipMaker.zoom(1f) > ClipMaker.zoom(0f));
    }

    @Test
    public void musicIsComposedForTheClips() {
        short[] a = ClipMusic.compose(ClipMusic.UPBEAT, 3, 7), b = ClipMusic.compose(ClipMusic.UPBEAT, 3, 7);
        assertEquals("stereo, 44.1 kHz", 3 * ClipMusic.RATE * 2, a.length);
        assertTrue("the same each time", java.util.Arrays.equals(a, b));
        int peak = 0;
        for (short v : a) {
            peak = Math.max(peak, Math.abs(v));
        }
        assertTrue("heard, not too loud: " + peak, peak > 15000 && peak < 30000);
        assertEquals("fades in from silence", 0, a[0]);
        assertTrue("fades out", Math.abs(a[a.length - 1]) < 100);
        assertFalse(java.util.Arrays.equals(a, ClipMusic.compose(ClipMusic.CALM, 3, 7)));
        assertEquals(ClipMusic.CALM, ClipMusic.mood("something chill"));
        assertEquals(ClipMusic.NONE, ClipMusic.mood("no music"));
        assertEquals(ClipMusic.OWN, ClipMusic.mood("use my song"));
        assertEquals("not their song: calm", ClipMusic.CALM, ClipMusic.mood("make my videos calm"));
        assertEquals(ClipMusic.UPBEAT, ClipMusic.mood(""));
        assertTrue(ClipMusic.isAudio("/x/a.MP3") && !ClipMusic.isAudio("/x/a.mp4"));
        Campaign c = new Campaign();
        c.music = ClipMusic.OWN;
        c.song = "/x/song.mp3";
        Campaign back = Campaign.of(c.json());
        assertEquals(ClipMusic.OWN, back.music);
        assertEquals("/x/song.mp3", back.song);
        assertEquals("upbeat unless chosen", ClipMusic.UPBEAT, new Campaign().music);
    }

    @Test
    public void missedPostsAreCaughtUpAndMissedSharesOfferedAgain() throws Exception {
        long now = 10_000_000L;
        Campaign c = campaign("late", Campaign.Status.ACTIVE, now - 60_000, now + 3_600_000);
        Campaign paused = campaign("paused", Campaign.Status.PAUSED, now - 60_000);
        assertEquals("the 9:09 post, seen at 9:10", 1, CampaignRunner.overdue(java.util.Arrays.asList(c, paused), now));

        // put off for the internet: due again the moment it's back, not at its retry time
        Campaign.Item later = c.items.get(1);
        later.result = CampaignRunner.OFFLINE_WAITING;
        assertEquals(1, CampaignRunner.backOnline(c, now));
        assertEquals(now, later.at);
        assertEquals(2, CampaignRunner.overdue(java.util.Arrays.asList(c), now));

        // a post to share from its app, offered while the person was away
        Campaign.Item share = c.items.get(0);
        share.handoff = true;
        share.network = "whatsapp";
        share.state = Campaign.State.POSTED;
        assertEquals(1, CampaignRunner.missedShares(java.util.Arrays.asList(c), now).size());
        assertTrue("not after a day", CampaignRunner.missedShares(java.util.Arrays.asList(c), now + CampaignRunner.SHARE_GRACE_MS).isEmpty());
        share.shared = true;
        assertTrue("shared: not offered again", CampaignRunner.missedShares(java.util.Arrays.asList(c), now).isEmpty());
        assertTrue("kept", Campaign.of(c.json()).items.get(0).shared);

        Context ctx = RuntimeEnvironment.getApplication();
        share.shared = false;
        CampaignRunner.store(ctx).put(c);
        CampaignRunner.shared(ctx, "late", share.id, true);
        Campaign.Item back = CampaignRunner.item(CampaignRunner.store(ctx).get("late"), share.id);
        assertTrue(back.shared);
        assertTrue(back.result, back.result.contains("let it go"));
        CampaignRunner.store(ctx).remove("late");
    }
}
