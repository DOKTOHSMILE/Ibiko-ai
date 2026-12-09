package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The sales funnel of the campaigns: every post carries its own WhatsApp link, whose first message ends with a short
 * reference ("ref Q4-7": the campaign's code, the post's number), so a chat that starts from a post says which one. The
 * chats (seen in WhatsApp's notifications, with the person's permission) are kept here with their stage: talking,
 * interested, customer (with the amount), or lost. Leads found by the campaign are the funnel's first step. Only a
 * message carrying a campaign's reference is kept: no other message is read into it. Thread-safe; pure Java.
 */
public final class Funnel {
    public enum Stage { TALKING, INTERESTED, CUSTOMER, LOST }

    /** One chat that started from a post. */
    public static final class Chat {
        public String id = "", campaign = "", item = "", ref = "", who = "", first = "";
        public long at;
        public Stage stage = Stage.TALKING;
        /** What they paid, in the person's own words or number ("₦15,000"), when a customer. */
        public String amount = "";

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("id", id);
            m.put("campaign", campaign);
            m.put("item", item);
            m.put("ref", ref);
            m.put("who", who);
            m.put("first", first);
            m.put("at", (double) at);
            m.put("stage", stage.name());
            m.put("amount", amount);
            return m;
        }

        static Chat of(Object o) {
            Map<String, Object> m = MiniJson.obj(o);
            Chat c = new Chat();
            c.id = MiniJson.str(m.get("id"), "");
            c.campaign = MiniJson.str(m.get("campaign"), "");
            c.item = MiniJson.str(m.get("item"), "");
            c.ref = MiniJson.str(m.get("ref"), "");
            c.who = MiniJson.str(m.get("who"), "");
            c.first = MiniJson.str(m.get("first"), "");
            c.at = (long) MiniJson.num(m.get("at"), 0);
            try {
                c.stage = Stage.valueOf(MiniJson.str(m.get("stage"), "TALKING"));
            } catch (IllegalArgumentException e) {
                c.stage = Stage.TALKING;
            }
            c.amount = MiniJson.str(m.get("amount"), "");
            return c;
        }
    }

    /** A campaign's two-character code, from its id: the same every time. */
    public static String code(String campaignId) {
        String a = "ABCDEFGHJKLMNPQRSTUVWXYZ", d = "23456789";
        int h = Math.abs((campaignId == null ? "" : campaignId).hashCode());
        return "" + a.charAt(h % a.length()) + d.charAt((h / a.length()) % d.length());
    }

    /** A post's reference: its campaign's code and its number in the campaign ("Q4-7"). */
    public static String ref(Campaign c, Campaign.Item it) {
        int n = c.items.indexOf(it) + 1;
        String tail = it.id.replaceAll("^.*-", "");
        return code(c.id) + "-" + (tail.matches("\\d{1,4}") ? tail : String.valueOf(Math.max(1, n)));
    }

    /** The reference a lead's reply carries ("Q4-L"): chats from leads count for the campaign, not a post. */
    public static String leadRef(String campaignId) {
        return code(campaignId) + "-L";
    }

    private static final Pattern REF = Pattern.compile("(?i)\\bref[:\\s]*([A-Z][2-9]-(?:\\d{1,4}|L))\\b");

    /** The reference in a message, upper case, or null. */
    public static String refIn(String message) {
        if (message == null) {
            return null;
        }
        Matcher m = REF.matcher(message);
        return m.find() ? m.group(1).toUpperCase(Locale.ROOT) : null;
    }

    /** The greeting a post's WhatsApp link opens with, its reference at the end. */
    public static String greeting(Campaign.Brief b, String ref) {
        return WhatsApp.greeting(b) + " (ref " + ref + ")";
    }

    /** The post's own WhatsApp link (with its reference), or "" when the campaign has no WhatsApp. */
    public static String link(Campaign c, String ref) {
        String l = WhatsApp.link(c.brief.whatsapp, greeting(c.brief, ref));
        return l == null ? "" : l;
    }

    /**
     * Gives each post its own tracked link: the campaign's plain chat link in the text becomes the post's (with its
     * reference). A post without the plain link is left as it is.
     */
    public static void track(Campaign c) {
        String plain = c.brief.chat();
        if (plain.isEmpty()) {
            return;
        }
        for (Campaign.Item it : c.items) {
            if (it.state == Campaign.State.PLANNED && it.text.contains(plain)) {
                it.text = it.text.replace(plain, link(c, ref(c, it)));
            }
        }
    }

    private final File file;
    private final List<Chat> chats = new ArrayList<Chat>();

    public Funnel(File dir) {
        this.file = new File(dir, "funnel.json");
        try {
            if (file.isFile()) {
                for (Object o : MiniJson.list(MiniJson.parse(new String(java.nio.file.Files.readAllBytes(file.toPath()),
                        StandardCharsets.UTF_8)))) {
                    chats.add(Chat.of(o));
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // starts empty
        }
    }

    /** The day a chat is counted once: the same person writing again with the same reference the same day is one chat. */
    static final long SAME_CHAT_MS = 24 * 3_600_000L;

    /**
     * A message with a campaign's reference arrived: kept as a chat from that post (once a day per person and
     * reference). False when it isn't one of the campaigns', or is already counted.
     */
    public synchronized boolean heard(String who, String message, long at, List<Campaign> campaigns) {
        String ref = refIn(message);
        if (ref == null) {
            return false;
        }
        String code = ref.substring(0, 2);
        Campaign from = null;
        String item = "";
        for (Campaign c : campaigns) {
            if (code(c.id).equals(code)) {
                from = c;
                for (Campaign.Item it : c.items) {
                    if (ref.equals(ref(c, it))) {
                        item = it.id;
                    }
                }
            }
        }
        if (from == null) {
            return false;
        }
        String person = who == null || who.trim().isEmpty() ? "someone" : who.trim();
        for (Chat c : chats) {
            if (c.ref.equals(ref) && c.who.equalsIgnoreCase(person) && Math.abs(at - c.at) < SAME_CHAT_MS) {
                return false;
            }
        }
        Chat c = new Chat();
        c.id = from.id + ":" + at + ":" + Math.abs(person.hashCode());
        c.campaign = from.id;
        c.item = item;
        c.ref = ref;
        c.who = person;
        String m = message.replaceAll("\\s+", " ").trim();
        c.first = m.length() > 140 ? m.substring(0, 140) + "…" : m;
        c.at = at;
        chats.add(c);
        return true;
    }

    public synchronized List<Chat> of(String campaignId) {
        List<Chat> out = new ArrayList<Chat>();
        for (Chat c : chats) {
            if (c.campaign.equals(campaignId)) {
                out.add(c);
            }
        }
        out.sort((a, b) -> Long.compare(b.at, a.at));
        return out;
    }

    /** How many chats a post started. */
    public synchronized int chatsFrom(String itemId) {
        int n = 0;
        for (Chat c : chats) {
            n += c.item.equals(itemId) ? 1 : 0;
        }
        return n;
    }

    public synchronized void stage(String chatId, Stage s, String amount) {
        for (Chat c : chats) {
            if (c.id.equals(chatId)) {
                c.stage = s;
                c.amount = s == Stage.CUSTOMER && amount != null ? amount.trim() : c.amount;
            }
        }
    }

    public synchronized void forget(String campaignId) {
        chats.removeIf(c -> c.campaign.equals(campaignId));
    }

    public synchronized void save() throws IOException {
        List<Object> list = new ArrayList<Object>();
        for (Chat c : chats) {
            list.add(c.json());
        }
        File tmp = new File(file.getPath() + ".tmp");
        java.nio.file.Files.write(tmp.toPath(), MiniJson.write(list).getBytes(StandardCharsets.UTF_8));
        if (!tmp.renameTo(file)) {
            file.delete();
            tmp.renameTo(file);
        }
    }

    /** A campaign's funnel: {leads found, contacted, chats, interested, customers}. */
    public synchronized int[] counts(Campaign c, List<Lead> leads) {
        int found = 0, contacted = 0, talking = 0, interested = 0, customers = 0;
        for (Lead l : leads) {
            if (!l.campaign.equals(c.id) || l.kind != Lead.Kind.LEAD) {
                continue;
            }
            found++;
            if (l.state == Lead.State.SENT) {
                contacted++;
                talking += l.stage == Lead.Stage.TALKING ? 1 : 0;
                customers += l.stage == Lead.Stage.BOUGHT ? 1 : 0;
            }
        }
        for (Chat ch : chats) {
            if (!ch.campaign.equals(c.id) || ch.stage == Stage.LOST) {
                continue;
            }
            talking++;
            interested += ch.stage == Stage.INTERESTED || ch.stage == Stage.CUSTOMER ? 1 : 0;
            customers += ch.stage == Stage.CUSTOMER ? 1 : 0;
        }
        return new int[]{found, contacted, talking, interested, customers};
    }

    /** The goal's kinds: what the number counts. */
    public static final String[] GOALS = {"chats", "leads", "customers"};

    /** How far the campaign is toward its goal: {reached, target}; target 0 when it has none. */
    public int[] progress(Campaign c, List<Lead> leads) {
        int[] n = counts(c, leads);
        int reached = "leads".equals(c.goalKind) ? n[0] : "customers".equals(c.goalKind) ? n[4] : n[2];
        return new int[]{reached, Math.max(0, c.goalTarget)};
    }
}
