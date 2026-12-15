package ai.ibiko.marketing;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

import ai.ibiko.brain.MiniJson;

/** The brokered deals, kept only on the phone in one JSON file (written whole, through a temporary file). */
public final class DealStore {
    public static final int MOST = 500;
    private final File file;

    public DealStore(File file) {
        this.file = file;
    }

    public static DealStore of(android.content.Context c) {
        return new DealStore(new File(new File(c.getFilesDir(), "agent"), "deals.json"));
    }

    /** Every deal, the latest first. */
    public synchronized List<Deal> all() {
        List<Deal> out = new ArrayList<Deal>();
        if (!file.isFile()) {
            return out;
        }
        try {
            for (Object o : MiniJson.list(MiniJson.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)))) {
                out.add(Deal.of(o));
            }
        } catch (IOException | RuntimeException ignored) {
            // an unreadable file starts empty rather than stopping the app
        }
        out.sort((a, b) -> Long.compare(b.lastAt, a.lastAt));
        return out;
    }

    public synchronized Deal get(String id) {
        for (Deal d : all()) {
            if (d.id.equals(id)) {
                return d;
            }
        }
        return null;
    }

    public synchronized void put(Deal d) throws IOException {
        List<Deal> all = all();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).id.equals(d.id)) {
                all.remove(i);
            }
        }
        all.add(0, d);
        while (all.size() > MOST) {
            all.remove(all.size() - 1);
        }
        List<Object> out = new ArrayList<Object>();
        for (Deal x : all) {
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

    public synchronized void remove(String id) throws IOException {
        Deal gone = get(id);
        if (gone == null) {
            return;
        }
        List<Deal> keep = all();
        keep.removeIf(d -> d.id.equals(id));
        List<Object> out = new ArrayList<Object>();
        for (Deal x : keep) {
            out.add(x.json());
        }
        File tmp = new File(file.getPath() + ".tmp");
        Files.write(tmp.toPath(), MiniJson.write(out).getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
}
