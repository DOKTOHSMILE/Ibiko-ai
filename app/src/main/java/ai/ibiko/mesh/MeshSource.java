package ai.ibiko.mesh;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * A download from connected Ibikos instead of the internet ({@link ai.ibiko.llm.ModelDownloader.Source}). The file is
 * read from whichever connected Ibiko in reach has it, over Wi-Fi Direct, resuming where it stopped; a holder that
 * fails is passed over for the next. The downloader checks the size and SHA-256 as it does for any source, so a wrong
 * or damaged file from a peer is deleted, never loaded.
 */
public final class MeshSource implements ai.ibiko.llm.ModelDownloader.Source {
    /** How long connected Ibikos are given to say they have the file. */
    static final long ASK_MS = 4_000;

    private final String name;
    private final List<String> holders;
    private int at;

    MeshSource(String name, List<String> holders) {
        this.name = name;
        this.holders = holders;
    }

    /** A source for this file from connected Ibikos in reach, or null when none has it (or the network is off). */
    public static MeshSource find(String name) {
        Mesh m = MeshService.current();
        if (m == null || name == null) {
            return null;
        }
        Map<String, List<String>> who = m.whoHas(Collections.singletonList(name), ASK_MS);
        List<String> h = who.get(name);
        return h == null || h.isEmpty() ? null : new MeshSource(name, new ArrayList<String>(h));
    }

    /** The Ibiko it comes from now (a node id). */
    public synchronized String holder() {
        return holders.get(Math.min(at, holders.size() - 1));
    }

    @Override
    public synchronized java.io.InputStream open(long from) throws java.io.IOException {
        java.io.IOException last = null;
        while (at < holders.size()) {
            try {
                return MeshTunnel.file(holders.get(at), name, from);
            } catch (java.io.IOException e) {
                last = e;
                at++; // the next Ibiko that has it
            }
        }
        throw last != null ? last : new java.io.IOException("no connected Ibiko has " + name);
    }
}
