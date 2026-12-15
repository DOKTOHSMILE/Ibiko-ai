package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ai.ibiko.brain.MiniJson;

/**
 * One customer on their way to buying, through the 9 stages of the conversion engine: from found to retained. The
 * card keeps where they came from, what they want, the words of the chat so far, and a readiness score from 0 to
 * 100 read from those words. Pure Java.
 */
public final class Customer {
    /** The 9 stages, in order. */
    public enum Stage {
        FOUND("Found"), INTEREST("Interest known"), ADDED("Added"), ENGAGED("Engaged"), WHATSAPP("On WhatsApp"),
        MATCHED("Product matched"), READY("Ready to buy"), PAID("Ordered and paid"), RETAINED("Retained");

        public final String shown;

        Stage(String shown) {
            this.shown = shown;
        }
    }

    public String id = "", name = "", phone = "", source = "", interest = "", area = "", budget = "", product = "", note = "";
    public Stage stage = Stage.FOUND;
    /** The chat so far, newest last: lines starting "them: " or "us: ". */
    public final List<String> chat = new ArrayList<String>();
    public long at, lastAt, paidAt;
    public long paid;
    /** Their email, if they gave it. */
    public String email = "";
    /** They agreed to get news (the newsletter); nobody else is sent it. */
    public boolean optIn;
    /** Not a fit: the owner marked them as someone who won't buy (wrong area, wants something else). They leave Leads
     *  and follow-ups but stay on the card list; unmarking brings them back. */
    public boolean notFit;
    /** How many referral rewards they've been given. */
    public int rewarded;

    /** Their words only (the lines they sent), lower case. */
    String theirWords() {
        StringBuilder b = new StringBuilder();
        for (String l : chat) {
            if (l.startsWith("them: ")) {
                b.append(' ').append(l.substring(6).toLowerCase(Locale.ROOT)).append(' ');
            }
        }
        return b.toString();
    }

    /** Adds a line of the chat and moves the stage forward when the words show it (never backward). */
    public void heard(String fromThem, long now) {
        if (fromThem == null || fromThem.trim().isEmpty()) {
            return;
        }
        chat.add("them: " + fromThem.trim());
        String ref = Experiment.ref(fromThem);
        if (!ref.isEmpty() && (source.isEmpty() || "WhatsApp".equals(source))) {
            source = "ref " + ref; // came through a tracking link
        }
        if (Newsletter.stops(fromThem)) {
            optIn = false; // asked for no more news
        }
        while (chat.size() > 60) {
            chat.remove(0);
        }
        lastAt = now;
        if (Readiness.score(this) >= Readiness.READY && stage.ordinal() < Stage.READY.ordinal()) {
            stage = Stage.READY;
        } else if (stage.ordinal() < Stage.INTEREST.ordinal()) {
            stage = Stage.INTEREST;
        }
    }

    /** Adds the owner's reply (sent after approval). */
    public void said(String fromUs, long now) {
        if (fromUs == null || fromUs.trim().isEmpty()) {
            return;
        }
        chat.add("us: " + fromUs.trim());
        lastAt = now;
        if (stage.ordinal() < Stage.ENGAGED.ordinal()) {
            stage = Stage.ENGAGED;
        }
    }

    /** The owner recorded the sale. */
    public void bought(long amount, long now) {
        paid += Math.max(0, amount);
        paidAt = now;
        lastAt = now;
        if (stage.ordinal() < Stage.PAID.ordinal()) {
            stage = Stage.PAID;
        }
    }

    Map<String, Object> json() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", id);
        m.put("name", name);
        m.put("phone", phone);
        m.put("source", source);
        m.put("interest", interest);
        m.put("area", area);
        m.put("budget", budget);
        m.put("product", product);
        m.put("note", note);
        m.put("stage", stage.name());
        m.put("chat", new ArrayList<Object>(chat));
        m.put("at", (double) at);
        m.put("lastAt", (double) lastAt);
        m.put("paidAt", (double) paidAt);
        m.put("paid", (double) paid);
        m.put("email", email);
        m.put("optIn", optIn);
        m.put("rewarded", (double) rewarded);
        m.put("notFit", notFit);
        return m;
    }

    static Customer of(Object o) {
        Map<String, Object> m = MiniJson.obj(o);
        Customer c = new Customer();
        c.id = MiniJson.str(m.get("id"), "");
        c.name = MiniJson.str(m.get("name"), "");
        c.phone = MiniJson.str(m.get("phone"), "");
        c.source = MiniJson.str(m.get("source"), "");
        c.interest = MiniJson.str(m.get("interest"), "");
        c.area = MiniJson.str(m.get("area"), "");
        c.budget = MiniJson.str(m.get("budget"), "");
        c.product = MiniJson.str(m.get("product"), "");
        c.note = MiniJson.str(m.get("note"), "");
        try {
            c.stage = Stage.valueOf(MiniJson.str(m.get("stage"), "FOUND"));
        } catch (IllegalArgumentException e) {
            c.stage = Stage.FOUND;
        }
        for (Object l : MiniJson.list(m.get("chat"))) {
            c.chat.add(String.valueOf(l));
        }
        c.at = (long) MiniJson.num(m.get("at"), 0);
        c.lastAt = (long) MiniJson.num(m.get("lastAt"), 0);
        c.paidAt = (long) MiniJson.num(m.get("paidAt"), 0);
        c.paid = (long) MiniJson.num(m.get("paid"), 0);
        c.email = MiniJson.str(m.get("email"), "");
        c.optIn = Boolean.TRUE.equals(m.get("optIn"));
        c.rewarded = (int) MiniJson.num(m.get("rewarded"), 0);
        c.notFit = Boolean.TRUE.equals(m.get("notFit"));
        return c;
    }
}
