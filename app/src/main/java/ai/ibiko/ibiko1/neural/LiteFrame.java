package ai.ibiko.ibiko1.neural;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Ibiko's lightweight on-device model: the frozen word vectors and one attention layer, plus a small head this phone
 * trains from answers the pilot marks right or wrong. No downloaded weights. The head is clipped, so a few
 * corrections can nudge a close call and cannot overturn a clear one. Recent turns are kept as context for a
 * follow-up whose words alone are thin ("when was he born?").
 */
public final class LiteFrame {
    /** 'IBKL' */
    static final int MAGIC = 0x49424B4C;
    static final int VERSION = 1;
    /** How many turns the model still has in front of it. */
    public static final int CONTEXT = 8;
    /** One learning step, and the most any single weight may grow. */
    static final float STEP = 0.05f, CLIP = 0.25f;
    /** The most the head may add to, or take from, the frozen match. */
    static final double HEAD_CAP = 0.12;

    private final Neural neural;
    private final File file;
    private final float[] head;
    private final ArrayDeque<Turn> context = new ArrayDeque<Turn>();
    private final Object lock = new Object();

    public LiteFrame(Neural neural, File dir) {
        if (neural == null) {
            throw new IllegalArgumentException("neural");
        }
        this.neural = neural;
        this.file = dir == null ? null : new File(dir, "lite.head");
        head = new float[neural.embeddings.dims];
        load();
    }

    /** One turn the model still remembers. */
    public static final class Turn {
        public final String role;
        public final String text;

        Turn(String role, String text) {
            this.role = role;
            this.text = text;
        }
    }

    /**
     * How well {@code candidate} answers {@code question}. With an untrained head this is exactly the neural match.
     * After corrections it moves by at most {@link #HEAD_CAP}.
     */
    public double score(String question, String candidate) {
        return score(neural.attention.read(question == null ? "" : question),
                neural.attention.read(candidate == null ? "" : candidate));
    }

    /** The same score when the question was already read (a passage scored against many sentences). */
    public double score(Attention.Reading question, Attention.Reading candidate) {
        if (question == null || candidate == null) {
            return 0;
        }
        double base = neural.attention.match(question, candidate);
        if (question.sentence == null || candidate.sentence == null) {
            return base;
        }
        double h = 0;
        synchronized (lock) {
            int n = Math.min(head.length, Math.min(question.sentence.length, candidate.sentence.length));
            for (int i = 0; i < n; i++) {
                h += head[i] * (candidate.sentence[i] - question.sentence[i]);
            }
        }
        if (h > HEAD_CAP) {
            h = HEAD_CAP;
        } else if (h < -HEAD_CAP) {
            h = -HEAD_CAP;
        }
        return base + h;
    }

    /** {@code candidates} best first. Ties keep their original order. Null and empty lines are dropped. */
    public List<String> rank(String question, List<String> candidates) {
        List<String> rows = new ArrayList<String>();
        List<Double> scores = new ArrayList<Double>();
        List<Integer> order = new ArrayList<Integer>();
        if (candidates != null) {
            for (String c : candidates) {
                if (c == null || c.isEmpty()) {
                    continue;
                }
                order.add(rows.size());
                rows.add(c);
                scores.add(score(question, c));
            }
        }
        order.sort((a, b) -> {
            int by = Double.compare(scores.get(b), scores.get(a));
            return by != 0 ? by : Integer.compare(a, b);
        });
        List<String> out = new ArrayList<String>(order.size());
        for (int i : order) {
            out.add(rows.get(i));
        }
        return out;
    }

    /** The candidate scoring above {@code floor}, or null. */
    public String best(String question, List<String> candidates, double floor) {
        String pick = null;
        double top = floor;
        if (candidates == null) {
            return null;
        }
        for (String c : candidates) {
            if (c == null || c.isEmpty()) {
                continue;
            }
            double s = score(question, c);
            if (s > top) {
                top = s;
                pick = c;
            }
        }
        return pick;
    }

    /** Remembers a turn. Older than {@link #CONTEXT} are dropped. */
    public void hear(String role, String text) {
        if (text == null) {
            return;
        }
        String t = text.trim();
        if (t.isEmpty()) {
            return;
        }
        if (t.length() > 2000) {
            t = t.substring(0, 2000);
        }
        synchronized (lock) {
            context.addLast(new Turn(role == null || role.isEmpty() ? "user" : role, t));
            while (context.size() > CONTEXT) {
                context.removeFirst();
            }
        }
    }

    public List<Turn> context() {
        synchronized (lock) {
            return new ArrayList<Turn>(context);
        }
    }

    /**
     * The sentence vector, pulled a little toward the latest turn so a short follow-up keeps what the talk was about.
     * Null when none of its words is known. The frozen match used by {@link #score} is not changed by this.
     */
    public float[] encode(String text) {
        float[] v = neural.attention.encode(text == null ? "" : text);
        if (v == null) {
            return null;
        }
        Turn prev;
        synchronized (lock) {
            prev = context.peekLast();
        }
        if (prev == null) {
            return v;
        }
        float[] p = neural.attention.encode(prev.text);
        if (p == null || p.length != v.length) {
            return v;
        }
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = v[i] * 0.85f + p[i] * 0.15f;
        }
        return Embeddings.normalise(out);
    }

    /**
     * One step from a marked answer. Right moves the head so that answer scores higher next time; wrong moves it
     * away. Weights stay inside {@link #CLIP}.
     */
    public void learn(String question, String answer, boolean right) {
        float[] q = neural.attention.encode(question == null ? "" : question);
        float[] a = neural.attention.encode(answer == null ? "" : answer);
        if (q == null || a == null || q.length != head.length || a.length != head.length) {
            return;
        }
        float step = right ? STEP : -STEP;
        synchronized (lock) {
            for (int i = 0; i < head.length; i++) {
                float w = head[i] + step * (a[i] - q[i]);
                if (w > CLIP) {
                    w = CLIP;
                } else if (w < -CLIP) {
                    w = -CLIP;
                }
                head[i] = w;
            }
            save();
        }
    }

    /** True when every head weight is still zero (nothing marked yet, or the file was unreadable). */
    public boolean untrained() {
        synchronized (lock) {
            for (float w : head) {
                if (w != 0f) {
                    return false;
                }
            }
            return true;
        }
    }

    private void load() {
        if (file == null || !file.isFile()) {
            return;
        }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if (in.readInt() != MAGIC || in.readInt() != VERSION) {
                return;
            }
            int d = in.readInt();
            if (d != head.length) {
                return;
            }
            for (int i = 0; i < d; i++) {
                head[i] = in.readFloat();
            }
        } catch (IOException e) {
            // a broken head is ignored; the frozen vectors still answer
        }
    }

    private void save() {
        if (file == null) {
            return;
        }
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            return;
        }
        File tmp = new File(file.getPath() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(head.length);
            for (float w : head) {
                out.writeFloat(w);
            }
        } catch (IOException e) {
            tmp.delete();
            return;
        }
        if (file.isFile() && !file.delete()) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(file)) {
            tmp.delete();
        }
    }
}
