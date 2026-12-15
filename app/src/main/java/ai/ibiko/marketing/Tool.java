package ai.ibiko.marketing;

import java.util.Map;

/**
 * One thing the marketing agent can do (research, draft, post, spend), with what it may touch and what it costs.
 * The agent core decides from its {@link Permission} whether it runs at once or waits for the owner.
 */
public interface Tool {
    /** How far a tool reaches: reading and drafting stay on the phone; publishing and spending go out. */
    enum Permission {
        READ, DRAFT, PUBLISH, SPEND;

        /** Whether this leaves the phone (seen by others, or money paid). */
        public boolean outward() {
            return this == PUBLISH || this == SPEND;
        }
    }

    /** Its short name, as the brain and the ledger write it: "post", "record_sale". */
    String name();

    /** What it does and the arguments it takes, in one line, for the brain. */
    String schema();

    Permission permission();

    /** What one run costs in naira (0 when free); spending tools say how much they will spend. */
    long cost(Map<String, String> args);

    /** Runs it. Off the main thread; throws only on a programming error, says a failure in the result. */
    Result run(Map<String, String> args);

    /** What happened, in words the owner reads. */
    final class Result {
        public final boolean ok;
        public final String said;

        public Result(boolean ok, String said) {
            this.ok = ok;
            this.said = said == null ? "" : said;
        }
    }
}
