package ai.ibiko.llm;

/**
 * What the brain has been given and has written, for the Usage screen: the last call split the way the context
 * window is filled (instructions, conversation, this message, the reply), and today's totals. Tokens are counted
 * by the API when it reports them; otherwise estimated from the text (about four characters a token), and the
 * screen says which. Thread-safe. Pure Java.
 */
public final class UsageLog {
    /** One call to the brain. */
    public static final class Call {
        public final String brain;
        public final int window, system, conversation, message, reply;
        public final boolean measured;
        /** {@code millis}: the time spent writing the reply (from its first word); {@code firstMs}: the wait before it. */
        public final long millis, at, firstMs;

        public Call(String brain, int window, int system, int conversation, int message, int reply, boolean measured, long millis, long at) {
            this(brain, window, system, conversation, message, reply, measured, millis, at, 0);
        }

        public Call(String brain, int window, int system, int conversation, int message, int reply, boolean measured, long millis, long at,
                long firstMs) {
            this.firstMs = Math.max(0, firstMs);
            this.brain = brain;
            this.window = window;
            this.system = system;
            this.conversation = conversation;
            this.message = message;
            this.reply = reply;
            this.measured = measured;
            this.millis = millis;
            this.at = at;
        }

        /** Everything in the window: what was sent and what came back. */
        public int used() {
            return system + conversation + message + reply;
        }

        /** Tokens written a second while writing (the wait for the first word not counted), or 0. */
        public float speed() {
            return millis <= 0 ? 0f : reply * 1000f / millis;
        }
    }

    private Call last;
    private long day = -1;
    private int calls, tokensIn, tokensOut, failed;
    private long millis;
    /** Ibiko v1's own answers today: all of them, from its memory, from research. */
    private int own, ownMemory, ownResearch;

    /**
     * A call that isn't a chat reply (Ibiko v1 asking the API model, a Council review): counted in today's requests and
     * tokens, without replacing the last reply's context window.
     */
    public synchronized void recordSide(int tokensSent, int tokensWritten, long writingMs, long at) {
        roll(at);
        calls++;
        tokensIn += Math.max(0, tokensSent);
        tokensOut += Math.max(0, tokensWritten);
        millis += Math.max(0, writingMs);
    }

    /** Today, per provider: {requests answered, tokens sent, tokens written, failures, times it took over}. */
    private final java.util.LinkedHashMap<String, long[]> providers = new java.util.LinkedHashMap<String, long[]>();

    private long[] provider(String name) {
        return providers.computeIfAbsent(name == null ? "?" : name, k -> new long[5]);
    }

    /** A provider answered: its share of today's requests and tokens. */
    public synchronized void providerUsed(String name, int sent, int written, long at) {
        roll(at);
        long[] p = provider(name);
        p[0]++;
        p[1] += Math.max(0, sent);
        p[2] += Math.max(0, written);
    }

    /** A provider failed (out of credit, rate-limited, quiet…) and the next one was asked. */
    public synchronized void providerFailed(String name, long at) {
        roll(at);
        provider(name)[3]++;
    }

    /** A provider answered after the one before it failed. */
    public synchronized void providerSwitchedTo(String name, long at) {
        roll(at);
        provider(name)[4]++;
    }

    /** Today's numbers per provider, in the order they were first used: name → {requests, sent, written, failures, took over}. */
    public synchronized java.util.Map<String, long[]> providersToday(long now) {
        roll(now);
        java.util.LinkedHashMap<String, long[]> out = new java.util.LinkedHashMap<String, long[]>();
        for (java.util.Map.Entry<String, long[]> e : providers.entrySet()) {
            out.put(e.getKey(), e.getValue().clone());
        }
        return out;
    }

    /** Ibiko v1's answers today that were neither from memory nor researched: small talk, maths, app actions. */
    public synchronized int ownOtherToday(long now) {
        roll(now);
        return Math.max(0, own - ownMemory - ownResearch);
    }

    /** How Ibiko v1 answered: from what it knows, or by researching. */
    public enum Own { MEMORY, RESEARCH, OTHER }

    /** Ibiko v1 answered (no model call, so no tokens: counted on its own). */
    public synchronized void recordOwn(Own how, long at) {
        roll(at);
        own++;
        if (how == Own.MEMORY) {
            ownMemory++;
        } else if (how == Own.RESEARCH) {
            ownResearch++;
        }
    }

    public synchronized int ownToday(long now) {
        roll(now);
        return own;
    }

    public synchronized int ownMemoryToday(long now) {
        roll(now);
        return ownMemory;
    }

    public synchronized int ownResearchToday(long now) {
        roll(now);
        return ownResearch;
    }

    /** About four characters of English (or code) a token: an estimate, marked as one. */
    public static int estimate(String text) {
        return text == null || text.isEmpty() ? 0 : Math.max(1, (text.length() + 3) / 4);
    }

    public synchronized void record(Call c) {
        roll(c.at);
        last = c;
        calls++;
        tokensIn += c.system + c.conversation + c.message;
        tokensOut += c.reply;
        millis += c.millis;
    }

    public synchronized void failure(long at) {
        roll(at);
        failed++;
    }

    public synchronized Call last() {
        return last;
    }

    public synchronized int callsToday(long now) {
        roll(now);
        return calls;
    }

    public synchronized int inToday(long now) {
        roll(now);
        return tokensIn;
    }

    public synchronized int outToday(long now) {
        roll(now);
        return tokensOut;
    }

    public synchronized int failedToday(long now) {
        roll(now);
        return failed;
    }

    /** Average tokens written a second today, or 0. */
    public synchronized float speedToday(long now) {
        roll(now);
        return millis <= 0 ? 0f : tokensOut * 1000f / millis;
    }

    /**
     * Today's totals and the last call as text, to keep across restarts; {@link #restore} reads it back. First line:
     * the day's totals; second line (when there was a call): the last call, so the context window is still shown after
     * the app restarts.
     */
    public synchronized String save() {
        String totals = day + " " + calls + " " + tokensIn + " " + tokensOut + " " + failed + " " + millis + " " + own + " " + ownMemory
                + " " + ownResearch;
        StringBuilder per = new StringBuilder();
        for (java.util.Map.Entry<String, long[]> e : providers.entrySet()) {
            long[] v = e.getValue();
            per.append("\nP\t").append(e.getKey().replace('\t', ' ').replace('\n', ' ')).append('\t').append(v[0]).append('\t')
                    .append(v[1]).append('\t').append(v[2]).append('\t').append(v[3]).append('\t').append(v[4]);
        }
        if (last == null) {
            return totals + (per.length() == 0 ? "" : "\n-" + per);
        }
        return totals + "\n" + last.brain.replace('\t', ' ').replace('\n', ' ') + "\t" + last.window + "\t" + last.system + "\t"
                + last.conversation + "\t" + last.message + "\t" + last.reply + "\t" + last.measured + "\t" + last.millis + "\t" + last.at
                + "\t" + last.firstMs + per;
    }

    public synchronized void restore(String saved, long now) {
        if (saved == null) {
            return;
        }
        String[] lines = saved.trim().split("\n");
        String[] f = lines[0].trim().split(" ");
        try {
            if ((f.length == 6 || f.length == 9) && Long.parseLong(f[0]) == dayOf(now)) {
                day = Long.parseLong(f[0]);
                calls = Integer.parseInt(f[1]);
                tokensIn = Integer.parseInt(f[2]);
                tokensOut = Integer.parseInt(f[3]);
                failed = Integer.parseInt(f[4]);
                millis = Long.parseLong(f[5]);
                if (f.length == 9) {
                    own = Integer.parseInt(f[6]);
                    ownMemory = Integer.parseInt(f[7]);
                    ownResearch = Integer.parseInt(f[8]);
                }
            }
        } catch (NumberFormatException e) {
            // a damaged line: start the day from zero
        }
        boolean today = day == dayOf(now);
        for (String l : lines) {
            String[] p = l.split("\t");
            if (today && p.length == 7 && "P".equals(p[0])) {
                try {
                    long[] v = provider(p[1]);
                    for (int i = 0; i < 5; i++) {
                        v[i] = Long.parseLong(p[2 + i]);
                    }
                } catch (NumberFormatException ignored) {
                    // that provider starts the day from zero
                }
            }
        }
        if (lines.length > 1 && last == null && !lines[1].startsWith("P\t") && !"-".equals(lines[1])) {
            String[] c = lines[1].split("\t");
            try {
                if (c.length == 9 || c.length == 10) {
                    last = new Call(c[0], Integer.parseInt(c[1]), Integer.parseInt(c[2]), Integer.parseInt(c[3]), Integer.parseInt(c[4]),
                            Integer.parseInt(c[5]), Boolean.parseBoolean(c[6]), Long.parseLong(c[7]), Long.parseLong(c[8]),
                            c.length == 10 ? Long.parseLong(c[9]) : 0);
                }
            } catch (NumberFormatException e) {
                // the last call is shown again after the next one
            }
        }
    }

    /** A new day (the phone's own time zone) starts the totals again. */
    private void roll(long now) {
        long d = dayOf(now);
        if (d != day) {
            day = d;
            calls = tokensIn = tokensOut = failed = own = ownMemory = ownResearch = 0;
            providers.clear();
            millis = 0;
        }
    }

    /** The day number {@link #save} writes, for tests. */
    public static long dayOfForTest(long millis) {
        return dayOf(millis);
    }

    static long dayOf(long millis) {
        return Math.floorDiv(millis + java.util.TimeZone.getDefault().getOffset(millis), 86_400_000L);
    }
}
