package ai.ibiko.marketing;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import ai.ibiko.brain.MiniJson;

/**
 * Payments from Paystack, through its official API with the owner's own secret key: each successful payment marks the
 * customer with that phone or email as paid, or adds them as a new paid customer, and is counted as a sale. A payment
 * is only counted once (by its reference). The reading and matching here are pure Java; the request is made by
 * {@link PaystackSync}.
 */
public final class Paystack {
    public static final String API = "https://api.paystack.co/transaction";
    public static final int PAGE = 100;

    private Paystack() {
    }

    /** One successful payment. */
    public static final class Payment {
        public String reference = "", email = "", phone = "", name = "";
        /** In naira (Paystack sends kobo). */
        public long amount;
        public long paidAt;
    }

    /** What an import did. */
    public static final class Import {
        public int marked, added, skipped;
        public long naira;
        public final List<Customer> changed = new ArrayList<Customer>();
        public final List<Payment> counted = new ArrayList<Payment>();

        public String said() {
            int n = counted.size();
            if (n == 0) {
                return "No new payments.";
            }
            return n + (n == 1 ? " new payment" : " new payments") + " (" + PaidCampaign.naira(naira) + "): " + marked
                    + " marked paid, " + added + " new " + (added == 1 ? "customer" : "customers") + ".";
        }
    }

    /** The request's address: successful payments since {@code from} (0: the last 30 days). */
    public static String url(long from, long now) {
        long since = from > 0 ? from : now - 30L * 86_400_000L;
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        iso.setTimeZone(TimeZone.getTimeZone("UTC"));
        return API + "?status=success&perPage=" + PAGE + "&from=" + iso.format(new Date(since));
    }

    /** The payments in Paystack's answer; an error answer throws with Paystack's message. */
    public static List<Payment> parse(String body) {
        Map<String, Object> top = MiniJson.obj(MiniJson.parse(body == null || body.trim().isEmpty() ? "{}" : body));
        if (!Boolean.TRUE.equals(top.get("status"))) {
            String why = MiniJson.str(top.get("message"), "Paystack didn't answer");
            throw new IllegalStateException(why);
        }
        List<Payment> out = new ArrayList<Payment>();
        for (Object o : MiniJson.list(top.get("data"))) {
            Map<String, Object> t = MiniJson.obj(o);
            if (!"success".equals(MiniJson.str(t.get("status"), "success"))) {
                continue;
            }
            Payment p = new Payment();
            p.reference = MiniJson.str(t.get("reference"), "");
            p.amount = Math.round(MiniJson.num(t.get("amount"), 0) / 100.0);
            p.paidAt = time(MiniJson.str(t.get("paid_at"), MiniJson.str(t.get("paidAt"), "")));
            Map<String, Object> c = MiniJson.obj(t.get("customer"));
            p.email = MiniJson.str(c.get("email"), "").trim();
            p.phone = MiniJson.str(c.get("phone"), "").trim();
            p.name = (MiniJson.str(c.get("first_name"), "").trim() + " " + MiniJson.str(c.get("last_name"), "").trim()).trim();
            if (!p.reference.isEmpty() && p.amount > 0) {
                out.add(p);
            }
        }
        return out;
    }

    static long time(String iso) {
        if (iso == null || iso.isEmpty()) {
            return 0;
        }
        String s = iso.replaceAll("\\.\\d+", "");
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssX", Locale.ROOT);
        try {
            return f.parse(s).getTime();
        } catch (java.text.ParseException e) {
            return 0;
        }
    }

    /**
     * Matches the payments to the customers (by phone, then email): each new payment marks its customer paid, or adds
     * a paid customer. {@code seen} holds the references already counted and gains the new ones.
     */
    public static Import apply(List<Payment> payments, List<Customer> customers, Set<String> seen, long now) {
        Import r = new Import();
        for (Payment p : payments) {
            if (seen.contains(p.reference)) {
                r.skipped++;
                continue;
            }
            seen.add(p.reference);
            Customer c = find(customers, p);
            if (c == null) {
                c = new Customer();
                String ref = p.reference.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
                c.id = Inbox.newId(p.paidAt > 0 ? p.paidAt : now, p.phone) + "p" + ref.substring(0, Math.min(6, ref.length()));
                c.name = p.name;
                c.phone = p.phone;
                c.email = p.email;
                c.source = "Paystack";
                c.at = p.paidAt > 0 ? p.paidAt : now;
                customers.add(c);
                r.added++;
            } else {
                r.marked++;
                if (c.email.isEmpty()) {
                    c.email = p.email;
                }
            }
            c.bought(p.amount, p.paidAt > 0 ? p.paidAt : now);
            if (!r.changed.contains(c)) {
                r.changed.add(c);
            }
            r.counted.add(p);
            r.naira += p.amount;
        }
        return r;
    }

    private static Customer find(List<Customer> customers, Payment p) {
        String d = CustomerStore.digits(p.phone);
        if (d.length() >= 7) {
            String tail = d.substring(d.length() - 7);
            for (Customer c : customers) {
                String k = CustomerStore.digits(c.phone);
                if (k.length() >= 7 && k.endsWith(tail)) {
                    return c;
                }
            }
        }
        if (!p.email.isEmpty()) {
            for (Customer c : customers) {
                if (c.email.trim().equalsIgnoreCase(p.email)) {
                    return c;
                }
            }
        }
        return null;
    }

    /** The references kept as one line (the newest 500), and back. */
    public static String keep(Set<String> seen) {
        List<String> all = new ArrayList<String>(seen);
        return String.join(",", all.subList(Math.max(0, all.size() - 500), all.size()));
    }

    public static Set<String> seen(String kept) {
        Set<String> out = new LinkedHashSet<String>();
        for (String r : (kept == null ? "" : kept).split(",")) {
            if (!r.trim().isEmpty()) {
                out.add(r.trim());
            }
        }
        return out;
    }
}
