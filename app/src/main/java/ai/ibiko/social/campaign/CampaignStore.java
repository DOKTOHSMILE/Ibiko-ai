package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The campaigns on this phone, in one file ({@code files/campaigns/campaigns.json}), saved whole or not at all. A file
 * that can't be read is set aside as {@code .unreadable} rather than overwritten, so no campaign is lost to one bad
 * save. Thread-safe; pure Java.
 */
public final class CampaignStore {
    /** Campaigns kept at once; the oldest finished ones go first. */
    public static final int MOST = 50;

    private final File file;
    private final List<Campaign> all = new ArrayList<Campaign>();

    /** True for the archive: deleted campaigns whose history is kept (never filtered as deleted). */
    private final boolean archive;

    public CampaignStore(File dir) {
        this(dir, "campaigns.json", false);
    }

    private CampaignStore(File dir, String name, boolean archive) {
        this.file = new File(dir, name);
        this.archive = archive;
        load();
        if (!archive) {
            all.removeIf(c -> deleted(dir, c.id)); // one written back by a late save before this fix: gone for good
        }
    }

    /** Deleted campaigns kept for their history (posts, results), read-only, in {@code archive.json}. */
    public static CampaignStore archive(File dir) {
        return new CampaignStore(dir, "archive.json", true);
    }

    /** The campaigns deleted, kept by id so that nothing still working on one (planning, posting) brings it back. */
    static final String DELETED = "deleted.txt";

    /** Whether the campaign {@code id} was deleted (kept in {@code dir}, the campaigns folder). */
    public static boolean deleted(File dir, String id) {
        File f = new File(dir, DELETED);
        if (id == null || !f.isFile()) {
            return false;
        }
        try {
            for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                if (line.trim().equals(id)) {
                    return true;
                }
            }
        } catch (IOException ignored) {
            // unreadable: treated as not deleted
        }
        return false;
    }

    /** Reads the file; false when it couldn't be read just now (nothing set aside: a passing error loses nothing). */
    private boolean load() {
        if (!file.isFile()) {
            return true;
        }
        byte[] bytes;
        try {
            if (file.length() > 16L * 1024 * 1024) {
                throw new IOException("too big");
            }
            bytes = Files.readAllBytes(file.toPath());
        } catch (IOException e) {
            return false;
        }
        List<Campaign> read = new ArrayList<Campaign>();
        try {
            Object parsed = MiniJson.parse(new String(bytes, StandardCharsets.UTF_8));
            for (Object o : MiniJson.list(MiniJson.obj(parsed).get("campaigns"))) {
                Campaign c = Campaign.of(o);
                if (!c.id.isEmpty()) {
                    read.add(c);
                }
            }
        } catch (RuntimeException e) {
            // really unreadable: set aside under its own name, kept for a look and never written over
            file.renameTo(aside(file));
            return true;
        }
        all.addAll(read);
        return true;
    }

    public synchronized List<Campaign> all() {
        return new ArrayList<Campaign>(all);
    }

    public synchronized Campaign get(String id) {
        for (Campaign c : all) {
            if (c.id.equals(id)) {
                return c;
            }
        }
        return null;
    }

    /** Keeps a campaign (a new one, or a changed one replacing its old copy) and saves. */
    public void put(Campaign c) throws IOException {
        // one writer at a time across every store object: each reads the file again first, so a write made through
        // another object (the runner, the studio, the optimizer) is kept, not overwritten by an old copy
        synchronized (WRITE) {
            synchronized (this) {
                fresh();
                putNow(c);
            }
        }
    }

    /** Every write in the process goes one at a time. */
    private static final Object WRITE = new Object();

    /** The file as it is now: what another store object wrote since this one loaded. */
    private void fresh() throws IOException {
        List<Campaign> before = new ArrayList<Campaign>(all);
        all.clear();
        if (!load()) {
            all.addAll(before); // the file couldn't be read this moment: never save a list missing the others
            throw new IOException("The campaigns file couldn't be read just now. Try again.");
        }
        if (!archive) {
            File dir = file.getParentFile();
            all.removeIf(o -> deleted(dir, o.id));
        }
    }

    /** A post already out stays out: a copy made before it went can't put it back in line (unless the owner asked). */
    static void keepPosted(Campaign onDisk, Campaign c) {
        for (Campaign.Item it : c.items) {
            if (it.state == Campaign.State.POSTED || it.repost) {
                it.repost = false;
                continue;
            }
            for (Campaign.Item was : onDisk.items) {
                if (was.id.equals(it.id) && was.state == Campaign.State.POSTED) {
                    it.state = was.state;
                    it.result = was.result;
                    it.url = was.url;
                    it.checked = was.checked;
                }
            }
        }
    }

    private void putNow(Campaign c) throws IOException {
        if (!archive && deleted(file.getParentFile(), c.id)) {
            return; // deleted: a planner or a posting run still holding it never writes it back
        }
        Campaign onDisk = get(c.id);
        if (onDisk != null && onDisk != c) {
            keepPosted(onDisk, c);
        }
        all.removeIf(o -> o.id.equals(c.id));
        all.add(c);
        while (all.size() > MOST) {
            Campaign drop = null;
            for (Campaign o : all) {
                if (o.status == Campaign.Status.DONE && (drop == null || o.createdAt < drop.createdAt)) {
                    drop = o;
                }
            }
            if (drop == null || archive) {
                break; // never a running or paused one; the archive keeps every one
            }
            all.remove(drop);
        }
        save();
    }

    public void remove(String id) throws IOException {
        synchronized (WRITE) {
            synchronized (this) {
                fresh();
                removeNow(id);
            }
        }
    }

    private void removeNow(String id) throws IOException {
        File dir = file.getParentFile();
        if (!archive && dir != null && !deleted(dir, id)) {
            dir.mkdirs();
            Files.write(new File(dir, DELETED).toPath(), (id + "\n").getBytes(StandardCharsets.UTF_8),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        }
        all.removeIf(o -> o.id.equals(id));
        save();
    }

    private void save() throws IOException {
        List<Object> list = new ArrayList<Object>();
        for (Campaign c : all) {
            list.add(c.json());
        }
        java.util.Map<String, Object> root = new java.util.LinkedHashMap<String, Object>();
        root.put("version", 1.0);
        root.put("campaigns", list);
        ai.ibiko.learn.SafeFile.write(file, MiniJson.write(root));
    }

    /** Where an unreadable file is set aside: "….unreadable", or with the time in it when one is already there. */
    static File aside(File f) {
        File a = new File(f.getPath() + ".unreadable");
        return a.exists() ? new File(f.getPath() + "." + System.currentTimeMillis() + ".unreadable") : a;
    }
}
