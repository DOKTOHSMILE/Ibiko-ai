package ai.ibiko.ibiko1;

import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * The IBL route measured against the usual readers on the same questions: right or not, and how long from the
 * question to the reply. A task type stays routed only if it is at least as right and faster (Ibiko1.iblRoutes).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class IblRoutingBenchTest {
    private static final class Chat implements Ibiko1.Host {
        final List<String> said = Collections.synchronizedList(new ArrayList<String>());
        @Override public String persona() { return "talk"; }
        @Override public void step(String step) { }
        @Override public void stepsDone() { }
        @Override public void say(String persona, String text) { said.add(text); }
        @Override public void askRating(String question, String answer) { }
        @Override public void noRating(String text) { }
        @Override public boolean ratingWaiting() { return false; }
        @Override public void clearRating() { }
        @Override public boolean online() { return false; }
        @Override public String sum(String message) { return null; }
        @Override public String recallTalk(String question) { return null; }
        @Override public void learnTalk(String question, String answer) { }
        @Override public void forgetTalk(String question) { }
        @Override public int talkSize() { return 0; }
        @Override public int shapes() { return 0; }
        @Override public List<String> aboutPilot() { return new ArrayList<String>(); }
        @Override public void answered(Ibiko1.How how) { }
        @Override public void note(String text) { }
        @Override public void later(Runnable r, long ms) { r.run(); }
        @Override public void onScreen(Runnable r) { r.run(); }
        @Override public android.content.Context context() { return RuntimeEnvironment.getApplication(); }
    }

    static final String[][] QUESTIONS = {
        {"percentage", "What is 15% of 840?", "126"},
        {"percentage", "What is 25% of 200?", "50"},
        {"percentage", "what is 12.5% of 80", "10"},
        {"percentage", "What is 7% of 1,250?", "87.5"},
        {"definition", "What does serendipity mean?", "chance|fortunate|luck"},
        {"definition", "Define photosynthesis", "light|plants|carbon"},
        {"definition", "What does ubiquitous mean?", "everywhere|present"},
        {"definition", "What's the meaning of resilient?", "recover|spring|elastic|tough"},
        {"fact", "What is the capital of Nigeria?", "Abuja"},
        {"fact", "What is the capital of France?", "Paris"},
        {"fact", "Who wrote Things Fall Apart?", "Achebe"},
        {"fact", "How many legs does a spider have?", "\\b(8|eight)\\b"},
    };

    private static long[] ask(Ibiko1 brain, Chat chat, String q, String[] out) throws InterruptedException {
        int n = chat.said.size();
        long start = System.nanoTime();
        brain.answer(q);
        for (int i = 0; i < 3000 && chat.said.size() == n; i++) {
            Thread.sleep(1);
        }
        long ms = (System.nanoTime() - start) / 1_000_000L;
        out[0] = chat.said.size() > n ? chat.said.get(n) : null;
        return new long[]{ms};
    }

    @Test(timeout = 600000)
    public void ibl_route_against_the_usual_readers() throws Exception {
        java.util.function.Function<String, java.io.InputStream> was = Plug.asset;
        Set<String> routes = Ibiko1.iblRoutes;
        Plug.asset = p -> {
            try {
                return new java.io.FileInputStream(new File("src/main/assets/" + p));
            } catch (java.io.IOException e) {
                return null;
            }
        };
        Plug.web = Plug.NONE;
        try {
            Store.reset();
            File files = Files.createTempDirectory("route").toFile();
            Ibiko1.warm(files);
            StringBuilder report = new StringBuilder("type        question                           usual (ms, right)   IBL (ms, right)\n");
            java.util.Map<String, long[]> byType = new java.util.LinkedHashMap<String, long[]>(); // usualMs, iblMs, usualRight, iblRight, n
            for (String[] q : QUESTIONS) {
                String[] a = new String[1];
                long[] t = new long[2];
                boolean[] right = new boolean[2];
                for (int mode = 0; mode < 2; mode++) {
                    Ibiko1.iblRoutes = mode == 0 ? new HashSet<String>() : new HashSet<String>(Arrays.asList(q[0]));
                    Chat chat = new Chat();
                    Ibiko1 brain = new Ibiko1(chat, new File(files, "brain" + mode));
                    ask(brain, chat, q[1], a); // warm
                    Chat chat2 = new Chat();
                    Ibiko1 brain2 = new Ibiko1(chat2, new File(files, "brain" + mode));
                    t[mode] = ask(brain2, chat2, q[1], a)[0];
                    right[mode] = a[0] != null && java.util.regex.Pattern.compile("(?i)" + q[2]).matcher(a[0]).find();
                    System.out.println((mode == 1 ? "IBL   " : "USUAL ") + q[1] + " -> " + (a[0] == null ? null : a[0].replace("\n", " / ")));
                }
                long[] s = byType.computeIfAbsent(q[0], k -> new long[5]);
                s[0] += t[0];
                s[1] += t[1];
                s[2] += right[0] ? 1 : 0;
                s[3] += right[1] ? 1 : 0;
                s[4]++;
                report.append(String.format("%-11s %-34s %6d %-5s %10d %-5s%n", q[0], q[1].length() > 34 ? q[1].substring(0, 34) : q[1], t[0], right[0],
                        t[1], right[1]));
            }
            report.append("\nper type: usual right/ms   IBL right/ms\n");
            for (java.util.Map.Entry<String, long[]> e : byType.entrySet()) {
                long[] s = e.getValue();
                report.append(String.format("%-11s %d/%d %6.0f ms    %d/%d %6.0f ms   -> %s%n", e.getKey(), s[2], s[4], s[0] / (double) s[4], s[3], s[4],
                        s[1] / (double) s[4], s[3] >= s[2] && s[1] < s[0] ? "KEEP" : "DROP"));
            }
            System.out.println(report);
            File out = new File("build/iq/ibl-route.txt");
            out.getParentFile().mkdirs();
            Files.write(out.toPath(), report.toString().getBytes("UTF-8"));
            assertTrue(report.toString(), report.length() > 0);
        } finally {
            Plug.asset = was;
            Ibiko1.iblRoutes = routes;
        }
    }
}
