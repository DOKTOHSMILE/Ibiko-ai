package ai.ibiko.social.campaign;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A campaign in one zip, to keep or send to a client: posts.csv (when, where, state, words, link), plan.txt (its brief
 * and schedule) and the pictures already made, numbered in posting order. Pictures not drawn yet are not drawn for
 * it. Pure Java: where a post's picture is comes in as a function.
 */
public final class CampaignExport {
    private CampaignExport() {
    }

    /** Where a post's picture file is, or null. */
    public interface Pictures {
        File of(Campaign.Item it);
    }

    /** The zip's file name: "Shoe-sale-week-posts.zip". */
    public static String fileName(Campaign c) {
        String n = (c.name == null || c.name.trim().isEmpty() ? "campaign" : c.name.trim()).replaceAll("[^A-Za-z0-9]+", "-")
                .replaceAll("^-|-$", "");
        if (n.isEmpty()) {
            n = "campaign"; // a name in other letters only
        }
        return (n.length() > 40 ? n.substring(0, 40) : n) + "-posts.zip";
    }

    static String csv(String v) {
        String t = v == null ? "" : v;
        return "\"" + t.replace("\"", "\"\"") + "\"";
    }

    /** posts.csv's text. */
    static String posts(Campaign c, TimeZone zone) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        f.setTimeZone(zone);
        StringBuilder b = new StringBuilder("number,when,network,state,format,words,link\n");
        int n = 0;
        for (Campaign.Item it : c.items) {
            n++;
            b.append(n).append(',').append(csv(f.format(new Date(it.at)))).append(',').append(csv(CampaignRunner.shown(it.network)))
                    .append(',').append(csv(it.state.name().toLowerCase(Locale.ROOT))).append(',').append(csv(c.formatOf(it)))
                    .append(',').append(csv(it.text)).append(',').append(csv(it.url)).append('\n');
        }
        return b.toString();
    }

    /** plan.txt's text: the brief and how it runs. */
    static String plan(Campaign c) {
        Campaign.Brief br = c.brief;
        StringBuilder b = new StringBuilder(c.name == null ? "" : c.name).append("\n\n");
        b.append("Runs: ").append(c.days).append(" days, ").append(c.perDay).append(" a day on each account, ").append(c.items.size())
                .append(" posts\n");
        String[][] lines = {{"Business", br.business}, {"Offer", br.offer}, {"Audience", br.audience}, {"Where", br.market},
                {"Goal", br.goal}, {"Tone", br.tone}, {"WhatsApp", br.whatsapp}, {"Link", br.link}, {"Facts", br.facts},
                {"Avoid", br.avoid}, {"Hashtags", br.hashtags}};
        for (String[] l : lines) {
            if (l[1] != null && !l[1].trim().isEmpty()) {
                b.append(l[0]).append(": ").append(l[1].trim()).append('\n');
            }
        }
        return b.toString();
    }

    /** Writes the zip to {@code out}; the number of pictures put in. */
    public static int write(Campaign c, File out, Pictures pictures, TimeZone zone) throws IOException {
        int pics = 0;
        File dir = out.getParentFile();
        if (dir != null) {
            dir.mkdirs();
        }
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out))) {
            put(z, "posts.csv", posts(c, zone).getBytes(StandardCharsets.UTF_8));
            put(z, "plan.txt", plan(c).getBytes(StandardCharsets.UTF_8));
            int n = 0;
            for (Campaign.Item it : c.items) {
                n++;
                File f = pictures == null ? null : pictures.of(it);
                if (f != null && f.isFile()) {
                    String ext = f.getName().contains(".") ? f.getName().substring(f.getName().lastIndexOf('.')) : ".jpg";
                    put(z, String.format(Locale.US, "pictures/%03d-%s%s", n, it.network.isEmpty() ? "post" : it.network, ext),
                            java.nio.file.Files.readAllBytes(f.toPath()));
                    pics++;
                }
            }
        }
        return pics;
    }

    private static void put(ZipOutputStream z, String name, byte[] data) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(data);
        z.closeEntry();
    }
}
