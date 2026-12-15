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
        /** The conversation so far, oldest first: {"them" or "us", the words, when}. At most {@link #LOG} kept. */
        public final List<String[]> log = new ArrayList<String[]>();
        /** The sales bot's replies today, and the day they were counted on. */
        public int botToday;
        public long botDay;
        /** The bot keeps out of this chat (handed to the person: a complaint, a deal, they asked for a person). */
        public boolean handedOver;
        /** A reply the bot drafted that waits for the person's tap, or "". */
        public String pending = "";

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
            List<Object> l = new ArrayList<Object>();
            for (String[] e : log) {
                l.add(java.util.Arrays.asList((Object) e[0], e[1], e[2]));
            }
            m.put("log", l);
            m.put("botToday", (double) botToday);
            m.put("botDay", (double) botDay);
            m.put("handedOver", handedOver);
            m.put("pending", pending);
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
            for (Object e : MiniJson.list(m.get("log"))) {
                List<String> v = MiniJson.strings(e);
                if (v.size() == 3) {
                    c.log.add(new String[]{v.get(0), v.get(1), v.get(2)});
                }
            }
            c.botToday = (int) MiniJson.num(m.get("botToday"), 0);
            c.botDay = (long) MiniJson.num(m.get("botDay"), 0);
            c.handedOver = Boolean.TRUE.equals(m.get("handedOver"));
            c.pending = MiniJson.str(m.get("pending"), "");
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

    /**
     * The post's own WhatsApp link, short so it reads cleanly in a post ("wa.me/2348031234567?text=Hi%20ref%20Q4-7"):
     * the customer's first message is just "Hi ref Q4-7", which still tells which post the chat came from. "" when the
     * campaign has no WhatsApp; a ready-made wa.me or group link the person gave stays as it is.
     */
    public static String link(Campaign c, String ref) {
        String l = WhatsApp.link(c.brief.whatsapp, "Hi ref " + ref);
        return l == null ? "" : l.replaceFirst("^https://(wa\\.me/)", "$1");
    }

    private static final Pattern LONG_LINK = Pattern.compile(
            "(?i)(?:https?://)?(?:wa\\.me/|api\\.whatsapp\\.com/send/?\\?phone=)(\\d{8,15})[?&]text=[^\\s]*?%28ref%20([A-Z][2-9]-(?:\\d{1,4}|L))%29");

    /**
     * A post planned before links were short carries the long greeting link ("wa.me/234…?text=Hello%2C%20I%20saw…
     * %28ref%20V9-7%29"): it goes out as the short one, with the same reference.
     */
    public static String shorten(String text) {
        text = WhatsApp.fixLinks(text); // "wa.me/+234…" or "wa.me/0803…" would not open a chat
        if (text == null || text.indexOf("%28ref%20") < 0) {
            return text;
        }
        Matcher m = LONG_LINK.matcher(text);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(b, Matcher.quoteReplacement("wa.me/" + m.group(1) + "?text=Hi%20ref%20" + m.group(2).toUpperCase(Locale.ROOT)));
        }
        m.appendTail(b);
        return b.toString();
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
    /** The file couldn't be read when this opened: saving would write over chats it never saw. */
    private boolean readFailed;
    /** Chats kept at once; the oldest finished ones (lost, or a customer) go first. */
    static final int MOST = 2000;

    public Funnel(File dir) {
        this.file = new File(dir, "funnel.json");
        byte[] bytes = null;
        try {
            if (file.isFile()) {
                bytes = java.nio.file.Files.readAllBytes(file.toPath());
            }
        } catch (IOException passing) {
            readFailed = true; // a passing error: the file stays where it is, and nothing is saved over it
        }
        if (bytes != null) {
            try {
                for (Object o : MiniJson.list(MiniJson.parse(new String(bytes, StandardCharsets.UTF_8)))) {
                    chats.add(Chat.of(o));
                }
            } catch (RuntimeException unreadable) {
                // starts empty, and the file is kept aside (never over an earlier one): [] is never saved over the chats
                chats.clear();
                file.renameTo(ai.ibiko.learn.SafeFile.aside(file));
            }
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
        c.log.add(new String[]{"them", m, String.valueOf(at)});
        chats.add(c);
        return true;
    }

    /** Messages kept in a chat's conversation. */
    static final int LOG = 24;
    /** A chat goes on (a later message without its reference) for this long after it began. */
    static final long FOLLOWS_MS = 7 * 24 * 3_600_000L;

    /** The chat {@code who} is in now (begun from a post within a week), or null. */
    public synchronized Chat open(String who, long now) {
        Chat best = null;
        for (Chat c : chats) {
            if (c.who.equalsIgnoreCase(who == null ? "" : who.trim()) && now - c.at < FOLLOWS_MS && c.stage != Stage.LOST
                    && (best == null || c.at > best.at)) {
                best = c;
            }
        }
        return best;
    }

    /** Adds a message to a chat's conversation. */
    public synchronized void said(Chat c, String who, String words, long at) {
        c.log.add(new String[]{who, words == null ? "" : words.trim(), String.valueOf(at)});
        while (c.log.size() > LOG) {
            c.log.remove(0);
        }
    }

    public synchronized Chat get(String chatId) {
        for (Chat c : chats) {
            if (c.id.equals(chatId)) {
                return c;
            }
        }
        return null;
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
        if (readFailed) {
            throw new IOException("The sales chats couldn't be read when Ibiko started; restart it to save them.");
        }
        while (chats.size() > MOST) {
            Chat drop = null;
            for (Chat c : chats) {
                boolean done = c.stage == Stage.LOST || c.stage == Stage.CUSTOMER;
                if (done && (drop == null || c.at < drop.at)) {
                    drop = c;
                }
            }
            chats.remove(drop != null ? drop : chats.get(0));
        }
        List<Object> list = new ArrayList<Object>();
        for (Chat c : chats) {
            list.add(c.json());
        }
        ai.ibiko.learn.SafeFile.write(file, MiniJson.write(list)); // whole or not at all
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
