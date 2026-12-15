package ai.ibiko.marketing;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.OnTime;
import ai.ibiko.social.campaign.Sales;

/**
 * A business's month, written for its owner or for a client the owner runs it for: posts published, new customers,
 * sales and deals. Only the business's own numbers: never the owner's margin, a supplier or a cost price.
 */
public final class ClientReport {
    /** The month's numbers. */
    public int planned, published, customers, sales, deals;
    public long salesTotal, dealsTotal;
    public String month = "";

    private ClientReport() {
    }

    /** The start of the month holding {@code t}, and of the months before it ({@code back} months back). */
    public static long monthStart(long t, int back, TimeZone zone) {
        Calendar c = Calendar.getInstance(zone, Locale.UK);
        c.setTimeInMillis(t);
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.MONTH, -back);
        return c.getTimeInMillis();
    }

    /** The campaigns that belong to the business: its own, plus older ones with no business for the owner's own. */
    public static List<Campaign> of(Brand b, List<Campaign> all) {
        List<Campaign> out = new ArrayList<Campaign>();
        for (Campaign c : all) {
            String id = c.brief == null ? "" : c.brief.brandId;
            if (b.id.equals(id) || (!b.client && id.isEmpty())) {
                out.add(c);
            }
        }
        return out;
    }

    /** The month from {@code from} (a month start) to the next month's start, counted from the business's records. */
    public static ClientReport build(Brand b, List<Campaign> campaigns, List<Sales.Sale> sold, List<Customer> people,
                                     List<Deal> dealt, long from, TimeZone zone) {
        long to = monthStart(from + 40L * 86_400_000L, 0, zone);
        ClientReport r = new ClientReport();
        SimpleDateFormat m = new SimpleDateFormat("MMMM yyyy", Locale.UK);
        m.setTimeZone(zone);
        r.month = m.format(new Date(from));
        OnTime ot = OnTime.of(of(b, campaigns), from, to - 1);
        r.planned = ot.due;
        r.published = ot.posted;
        for (Customer c : people) {
            r.customers += c.at >= from && c.at < to ? 1 : 0;
        }
        for (Sales.Sale s : sold) {
            if (s.at >= from && s.at < to) {
                r.sales++;
                r.salesTotal += s.amount;
            }
        }
        for (Deal d : dealt) {
            if (d.stage == Deal.Stage.DELIVERED && d.soldAt >= from && d.soldAt < to) {
                r.deals++;
                r.dealsTotal += d.paidIn > 0 ? d.paidIn : d.quoted > 0 ? d.quoted : d.price();
            }
        }
        return r;
    }

    /** The report as a message the owner can send. */
    public String text(String business) {
        StringBuilder b = new StringBuilder();
        b.append(business == null || business.trim().isEmpty() ? "Your business" : business.trim())
                .append(": monthly report, ").append(month).append("\n\n");
        b.append("Posts: ").append(published).append(" published");
        if (planned > 0) {
            b.append(" of ").append(planned).append(" planned (").append(Math.round(100.0 * published / planned)).append("%)");
        }
        b.append('\n');
        b.append("New customers: ").append(customers).append('\n');
        b.append("Sales recorded: ").append(sales);
        if (sales > 0) {
            b.append(", ").append(Sales.naira(salesTotal));
        }
        b.append('\n');
        if (deals > 0) {
            b.append("  including orders we sourced and delivered: ").append(deals).append(", ").append(Sales.naira(dealsTotal))
                    .append('\n');
        }
        b.append('\n').append(published == 0 && sales == 0
                ? "A quiet month. Next month we post steadily and follow up every enquiry."
                : "Next month we keep what worked and follow up every enquiry quickly.");
        return b.toString();
    }
}
