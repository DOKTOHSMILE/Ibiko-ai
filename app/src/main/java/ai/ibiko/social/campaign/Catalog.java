package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * The business's products, in one file ({@code files/catalog/products.json}), each photo beside it as a JPEG. Saved
 * whole or not at all; a file that can't be read is set aside, never overwritten. Thread-safe; pure Java.
 */
public final class Catalog {
    public static final int MOST = 200;
    /** A photo larger than this isn't put in a picture (it travels in the page as text). */
    static final long MOST_PHOTO = 1_500_000;
    /** In a picture's HTML, a product's photo is written as this and the id, and filled in when the picture is drawn. */
    public static final String PHOTO = "ibiko-photo:";

    private final File dir, file;
    private final List<Product> all = new ArrayList<Product>();

    public Catalog(File dir) {
        this.dir = dir;
        this.file = new File(dir, "products.json");
        load();
    }

    /** True while the file couldn't be read (a passing failure): nothing is saved over it until it is. */
    private boolean readFailed;

    private void load() {
        readFailed = false;
        all.clear();
        if (!file.isFile()) {
            return;
        }
        Object text = null;
        boolean unparseable = false;
        if (file.length() <= 4L * 1024 * 1024) {
            try {
                text = ai.ibiko.brain.JsonCache.parse(file, ai.ibiko.learn.SafeFile::read); // parsed once until it changes
            } catch (RuntimeException e) {
                unparseable = true; // set aside below, as before
            } catch (IOException e) {
                readFailed = true; // not set aside: the products are likely fine, and the next change reads again
                return;
            }
        }
        try {
            if (text == null) {
                throw new IllegalStateException(unparseable ? "unparseable" : "too big");
            }
            Object parsed = text;
            for (Object o : MiniJson.list(MiniJson.obj(parsed).get("products"))) {
                Product p = Product.of(o);
                if (!p.id.isEmpty()) {
                    all.add(p);
                }
            }
        } catch (RuntimeException e) {
            all.clear();
            file.renameTo(ai.ibiko.learn.SafeFile.aside(file));
        }
    }

    public synchronized List<Product> all() {
        List<Product> out = new ArrayList<Product>();
        for (Product p : all) {
            out.add(p.copy());
        }
        return out;
    }

    public synchronized Product get(String id) {
        for (Product p : all) {
            if (p.id.equals(id)) {
                return p.copy();
            }
        }
        return null;
    }

    /** Where a product's photo is kept. */
    public File photoFile(String id) {
        return new File(dir, safe(id) + ".jpg");
    }

    public synchronized void put(Product p) throws IOException {
        if (readFailed) {
            load();
            if (readFailed) {
                throw new IOException("the catalog couldn't be read just now; try again");
            }
        }
        if (p.name.trim().isEmpty()) {
            throw new IOException("a product needs a name");
        }
        all.removeIf(o -> o.id.equals(p.id));
        if (all.size() >= MOST) {
            throw new IOException("the catalog is full");
        }
        all.add(p.copy());
        save();
    }

    public synchronized void remove(String id) throws IOException {
        if (readFailed) {
            load();
            if (readFailed) {
                throw new IOException("the catalog couldn't be read just now; try again");
            }
        }
        for (Product o : all) {
            if (o.id.equals(id)) {
                for (String extra : o.more) {
                    photoFile(extra).delete();
                }
            }
        }
        all.removeIf(o -> o.id.equals(id));
        photoFile(id).delete();
        save();
    }

    private void save() throws IOException {
        if (readFailed) {
            throw new IOException("the catalog couldn't be read just now; try again");
        }
        List<Object> list = new ArrayList<Object>();
        for (Product p : all) {
            list.add(p.json());
        }
        java.util.Map<String, Object> root = new java.util.LinkedHashMap<String, Object>();
        root.put("version", 1.0);
        root.put("products", list);
        ai.ibiko.learn.SafeFile.write(file, MiniJson.write(root));
    }

    /** The photo reference for a post of a product: one of its photos, taking turns across posts. */
    public static String photoOf(Campaign c, Campaign.Item it) {
        if (it.product.isEmpty()) {
            return "";
        }
        if (c != null) {
            for (Product p : c.brief.products) {
                if (p.id.equals(it.product)) {
                    return PHOTO + safe(p.photoFor(it.id));
                }
            }
        }
        return PHOTO + safe(it.product);
    }

    public static String safe(String s) {
        String t = s == null ? "" : s.replaceAll("[^A-Za-z0-9_-]", "_");
        return t.isEmpty() ? "_" : t;
    }

    /**
     * The picture's HTML with each {@link #PHOTO} id replaced by the photo itself (a data address, so the picture
     * needs nothing from outside); a photo that is gone becomes a blank, so the picture still draws.
     */
    public String inline(String html) {
        if (html == null || !html.contains(PHOTO)) {
            return html;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(PHOTO) + "([A-Za-z0-9_-]+)").matcher(html);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(b, java.util.regex.Matcher.quoteReplacement(dataOf(photoFile(m.group(1)))));
        }
        m.appendTail(b);
        return b.toString();
    }

    /** A transparent pixel: what a missing photo becomes. */
    static final String BLANK = "data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7";

    static String dataOf(File f) {
        try {
            if (f.isFile() && f.length() <= MOST_PHOTO) {
                return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(f.toPath()));
            }
        } catch (IOException ignored) {
            // drawn without it
        }
        return BLANK;
    }
}
