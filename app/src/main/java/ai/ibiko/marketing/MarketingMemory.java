package ai.ibiko.marketing;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ai.ibiko.brain.MiniJson;

/**
 * What the marketing agent has learned about this business, kept between weeks: what sold, what customers ask,
 * which posts worked, facts about the market. Each fact says where it came from and whether it is verified (seen in
 * the owner's own sales or results) or assumed (read or guessed), so plans lean on the verified ones.
 */
public final class MarketingMemory {
    public static final int MOST = 200;

    /** One thing learned. */
    public static final class Fact {
        public String topic = "", text = "", source = "";
        public boolean verified;
        public long at;

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("topic", topic);
            m.put("text", text);
            m.put("source", source);
            m.put("verified", verified);
            m.put("at", at);
            return m;
        }

        static Fact of(Object o) {
            Map<String, Object> m = MiniJson.obj(o);
            Fact f = new Fact();
            f.topic = MiniJson.str(m.get("topic"), "");
            f.text = MiniJson.str(m.get("text"), "");
            f.source = MiniJson.str(m.get("source"), "");
            f.verified = Boolean.TRUE.equals(m.get("verified"));
            f.at = (long) MiniJson.num(m.get("at"), 0);
            return f;
        }

        String key() {
            return topic.trim().toLowerCase(Locale.ROOT) + "|" + text.trim().toLowerCase(Locale.ROOT);
        }
    }

    private final File file;

    /** The business memory kept on this phone. */
    public static MarketingMemory of(android.content.Context c) {
        return new MarketingMemory(new File(new File(c.getFilesDir(), "agent"), "memory.json"));
    }

    public MarketingMemory(File file) {
        this.file = file;
    }

    public synchronized List<Fact> all() {
        List<Fact> out = new ArrayList<Fact>();
        if (!file.isFile()) {
            return out;
        }
        try {
            for (Object o : MiniJson.list(MiniJson.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)))) {
                out.add(Fact.of(o));
            }
        } catch (IOException | RuntimeException ignored) {
            // an unreadable memory starts empty rather than stopping the agent
        }
        return out;
    }

    /**
     * Keeps a fact. The same words on the same topic are one fact: kept once, verified if either copy is, dated by
     * the newest. Past {@link #MOST}, the oldest unverified fact goes first.
     */
    public synchronized void learn(Fact f) throws IOException {
        List<Fact> all = all();
        for (int i = all.size() - 1; i >= 0; i--) {
            Fact o = all.get(i);
            if (o.key().equals(f.key())) {
                f.verified |= o.verified;
                f.at = Math.max(f.at, o.at);
                all.remove(i);
            }
        }
        all.add(f);
        while (all.size() > MOST) {
            int drop = 0;
            for (int i = 0; i < all.size(); i++) {
                if (!all.get(i).verified) {
                    drop = i;
                    break;
                }
            }
            all.remove(drop);
        }
        List<Object> out = new ArrayList<Object>();
        for (Fact x : all) {
            out.add(x.json());
        }
        File dir = file.getParentFile();
        if (dir != null) {
            dir.mkdirs();
        }
        File tmp = new File(file.getPath() + ".tmp");
        Files.write(tmp.toPath(), MiniJson.write(out).getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    /** The facts for the brain: verified first, newest first within each, at most {@code most}. */
    public synchronized String brief(int most) {
        List<Fact> all = all();
        all.sort((a, b) -> a.verified != b.verified ? (a.verified ? -1 : 1) : Long.compare(b.at, a.at));
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < all.size() && i < most; i++) {
            Fact f = all.get(i);
            s.append("- [").append(f.verified ? "verified" : "assumed").append("] ").append(f.topic).append(": ")
                    .append(f.text).append(f.source.isEmpty() ? "" : " (" + f.source + ")").append('\n');
        }
        return s.toString();
    }
}
