package ai.ibiko.marketing;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

import ai.ibiko.brain.MiniJson;

/** The customers, kept on the phone in one JSON file (written whole, through a temporary file). */
public final class CustomerStore {
    public static final int MOST = 2000;
    private final File file;

    public CustomerStore(File file) {
        this.file = file;
    }

    public static CustomerStore of(android.content.Context c) {
        return new CustomerStore(new File(new File(c.getFilesDir(), "agent"), "customers.json"));
    }

    public synchronized List<Customer> all() {
        List<Customer> out = new ArrayList<Customer>();
        if (!file.isFile()) {
            return out;
        }
        try {
            for (Object o : MiniJson.list(MiniJson.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)))) {
                out.add(Customer.of(o));
            }
        } catch (IOException | RuntimeException ignored) {
            // an unreadable file starts empty rather than stopping the app
        }
        return out;
    }

    public synchronized Customer get(String id) {
        for (Customer c : all()) {
            if (c.id.equals(id)) {
                return c;
            }
        }
        return null;
    }

    /** The customer with this phone number (digits compared), or null. */
    public synchronized Customer byPhone(String phone) {
        String d = digits(phone);
        if (d.length() < 7) {
            return null;
        }
        for (Customer c : all()) {
            String k = digits(c.phone);
            if (!k.isEmpty() && (k.endsWith(d.substring(d.length() - 7)) && d.endsWith(k.substring(Math.max(0, k.length() - 7))))) {
                return c;
            }
        }
        return null;
    }

    /** Saves a customer (replacing the one with its id); the oldest quiet ones go past {@link #MOST}. */
    public synchronized void put(Customer c) throws IOException {
        List<Customer> all = all();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).id.equals(c.id)) {
                all.remove(i);
            }
        }
        all.add(c);
        all.sort((a, b) -> Long.compare(a.lastAt, b.lastAt));
        while (all.size() > MOST) {
            all.remove(0);
        }
        List<Object> out = new ArrayList<Object>();
        for (Customer x : all) {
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

    static String digits(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }
}
