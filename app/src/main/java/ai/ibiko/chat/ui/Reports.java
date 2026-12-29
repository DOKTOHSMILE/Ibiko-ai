package ai.ibiko.chat.ui;

import android.content.Context;

import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import ai.ibiko.marketing.ClientReport;
import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.marketing.Deal;
import ai.ibiko.marketing.DealStore;
import ai.ibiko.marketing.Experiment;
import ai.ibiko.marketing.PaidCampaign;
import ai.ibiko.social.campaign.ActivitySummary;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Results;
import ai.ibiko.social.campaign.Sales;
import ai.ibiko.social.intel.Followers;

/**
 * The reports that used to be their own screens, written as a {@link ReportCard} for the chat. Campaigns, sales,
 * customers, followers, experiments, ads, deals, posting, today and clients all use the same card.
 */
public final class Reports {
    private Reports() {
    }

    /** Which report a question is asking for, or null when it is not asking for one. */
    public static String forAsk(String said) {
        if (said == null) {
            return null;
        }
        String s = said.toLowerCase(Locale.ROOT);
        boolean report = s.matches("(?s).*(how (are|is|did)|\\breport\\b|\\bdigest\\b|numbers|performance|what went out|show me).*")
                || s.matches("(?s).*(campaigns|sales|followers|experiments|deals|clients).*(doing|status).*");
        if (!report) {
            return null;
        }
        if (s.contains("experiment")) {
            return "experiments";
        }
        if (s.contains("advert") || s.matches("(?s).*\\bads\\b.*")) {
            return "ads";
        }
        if (s.contains("follower")) {
            return "followers";
        }
        if (s.contains("client")) {
            return "clients";
        }
        if (s.contains("deal")) {
            return "deals";
        }
        if (s.contains("sale")) {
            return "sales";
        }
        if (s.contains("customer") || s.contains("lead") || s.contains("inbox")) {
            return "customers";
        }
        if (s.contains("digest") || s.contains("went out") || s.contains("today")) {
            return "today";
        }
        if (s.contains("post") && !s.contains("campaign")) {
            return "posting";
        }
        return "campaigns";
    }

    /** The report {@code which} ("campaigns", "sales", "customers", "followers", "experiments", "ads", "deals", "posting", "today", "clients"). */
    public static String of(Context c, String which) {
        String w = which == null ? "campaigns" : which;
        try {
            switch (w) {
                case "sales": return sales(c);
                case "customers": return customers(c);
                case "followers": return followers(c);
                case "experiments": return experiments(c);
                case "ads": return ads(c);
                case "deals": return deals(c);
                case "posting": return posting(c);
                case "today": return today(c);
                case "clients": return clients(c);
                default: return campaigns(c);
            }
        } catch (RuntimeException e) {
            return "# Report\nThat report couldn't be read (" + e.getClass().getSimpleName() + ").";
        }
    }

    private static String campaigns(Context c) {
        List<Campaign> all = CampaignRunner.store(c).all();
        long now = System.currentTimeMillis();
        Results results = CampaignRunner.results(c);
        ActivitySummary s = ActivitySummary.of(all, id -> results.of(id), CampaignRunner.sales(c).all(),
                ActivitySummary.monthStart(now, TimeZone.getDefault()));
        int running = 0;
        for (Campaign camp : all) {
            if (camp.status == Campaign.Status.ACTIVE) {
                running++;
            }
        }
        StringBuilder b = new StringBuilder("# Campaigns\n");
        b.append(all.size()).append(all.size() == 1 ? " campaign" : " campaigns").append('\n');
        b.append("|Running|").append(running).append('\n');
        b.append("|Posts out|").append(s.posts).append('\n');
        b.append("|Views|").append(Followers.shown(s.views)).append('\n');
        b.append("|Sales|").append(s.sales == 0 ? "none" : Sales.naira(s.salesTotal)).append('\n');
        b.append("## Campaigns\n");
        if (all.isEmpty()) {
            b.append("- None yet. Ask Ibiko to plan one.\n");
        }
        for (Campaign camp : all) {
            b.append("- ").append(camp.name == null || camp.name.isEmpty() ? "Untitled" : camp.name)
                    .append(" · ").append(camp.status.name().toLowerCase(Locale.ROOT))
                    .append(" · ").append(camp.progress()).append('\n');
        }
        return b.toString();
    }

    private static String sales(Context c) {
        long now = System.currentTimeMillis();
        long month = ActivitySummary.monthStart(now, TimeZone.getDefault());
        List<Sales.Sale> sold = CampaignRunner.sales(c).all();
        StringBuilder b = new StringBuilder("# Sales\nThis month\n");
        b.append("|Sales|").append(Sales.count(sold, month)).append('\n');
        b.append("|Taken|").append(Sales.naira(Sales.total(sold, month))).append('\n');
        b.append("## Latest\n");
        int n = 0;
        for (int i = sold.size() - 1; i >= 0 && n < 8; i--) {
            Sales.Sale sale = sold.get(i);
            if (sale.at < month) {
                continue;
            }
            b.append("- ").append(Sales.naira(sale.amount))
                    .append(sale.product == null || sale.product.isEmpty() ? "" : " · " + sale.product).append('\n');
            n++;
        }
        if (n == 0) {
            b.append("- No sale logged this month.\n");
        }
        return b.toString();
    }

    private static String customers(Context c) {
        List<Customer> all = CustomerStore.of(c).all();
        StringBuilder b = new StringBuilder("# Customers\n");
        b.append(ai.ibiko.marketing.Prospector.funnel(all).replace("\n", " · ")).append('\n');
        b.append("|People|").append(all.size()).append('\n');
        b.append("## Latest\n");
        int n = 0;
        for (int i = all.size() - 1; i >= 0 && n < 8; i--) {
            Customer p = all.get(i);
            String name = p.name == null || p.name.isEmpty() ? "Someone" : p.name;
            b.append("- ").append(name).append('\n');
            n++;
        }
        if (n == 0) {
            b.append("- No one in the inbox yet.\n");
        }
        return b.toString();
    }

    private static String followers(Context c) {
        List<Followers.Reading> all = Followers.all(c);
        long[] totals = Followers.totals(all);
        StringBuilder b = new StringBuilder("# Followers\nSigned-in accounts\n");
        b.append("|Followers|").append(totals[0] < 0 ? "—" : Followers.shown(totals[0])).append('\n');
        b.append("|Change|").append(totals[1] == 0 ? "—" : (totals[1] > 0 ? "+" : "") + Followers.shown(totals[1])).append('\n');
        b.append("## Accounts\n");
        if (all.isEmpty()) {
            b.append("- No account read yet. Open Accounts and Ibiko will look again.\n");
        }
        for (Followers.Reading r : all) {
            String who = r.label == null || r.label.isEmpty() ? (r.network == null ? "Account" : r.network.shown) : r.label;
            b.append("- ").append(who);
            if (r.now >= 0) {
                b.append(" · ").append(Followers.shown(r.now));
            }
            b.append('\n');
        }
        return b.toString();
    }

    private static String experiments(Context c) {
        List<Experiment> all = Experiment.load(Experiment.file(c));
        StringBuilder b = new StringBuilder("# Experiments\nWhich version brings people\n");
        b.append("|Tests|").append(all.size()).append('\n');
        b.append("## Versions\n");
        if (all.isEmpty()) {
            b.append("- No experiment yet.\n");
        }
        for (Experiment e : all) {
            for (Experiment.Version v : e.versions) {
                b.append("- ").append(e.product).append(" · ").append(v.angle)
                        .append(" · ").append(v.enquiries).append(" enquiries · ").append(v.sales).append(" sales\n");
            }
        }
        return b.toString();
    }

    private static String ads(Context c) {
        List<PaidCampaign> all = PaidCampaign.load(PaidCampaign.file(c));
        StringBuilder b = new StringBuilder("# Advertise\nPlans you launch yourself. Ibiko never spends.\n");
        b.append("|Plans|").append(all.size()).append('\n');
        b.append("## Plans\n");
        if (all.isEmpty()) {
            b.append("- No ad plan yet.\n");
        }
        for (PaidCampaign p : all) {
            b.append("- ").append(p.product == null || p.product.isEmpty() ? "Ad" : p.product)
                    .append(" · ").append(p.status == null ? "" : p.status.shown)
                    .append(" · ").append(PaidCampaign.naira(p.budget)).append('\n');
        }
        return b.toString();
    }

    private static String deals(Context c) {
        long now = System.currentTimeMillis();
        List<Deal> all = DealStore.of(c).all();
        Deal.Summary s = Deal.summary(all, now - 30L * 86_400_000L);
        StringBuilder b = new StringBuilder("# Deals\nLast 30 days\n");
        b.append("|Delivered|").append(s.delivered).append('\n');
        b.append("|Profit|").append(Deal.naira(s.profit)).append('\n');
        b.append("|Open|").append(s.open).append('\n');
        b.append("## Open\n");
        int n = 0;
        for (Deal d : all) {
            if (n >= 8) {
                break;
            }
            if (d.stage == Deal.Stage.DELIVERED || d.stage == Deal.Stage.CANCELLED) {
                continue;
            }
            b.append("- ").append(d.product == null || d.product.isEmpty() ? "Deal" : d.product)
                    .append(d.stage == null ? "" : " · " + d.stage.shown).append('\n');
            n++;
        }
        if (n == 0) {
            b.append("- No deals yet.\n");
        }
        return b.toString();
    }

    private static String posting(Context c) {
        long now = System.currentTimeMillis();
        List<Campaign> all = CampaignRunner.store(c).all();
        ai.ibiko.social.campaign.OnTime ot = ai.ibiko.social.campaign.OnTime.of(all, now - 30L * 86_400_000L, now);
        StringBuilder b = new StringBuilder("# Posting\nLast 30 days\n");
        b.append("|Due|").append(ot.due).append('\n');
        b.append("|Out|").append(ot.posted).append('\n');
        b.append("|On time|").append(ot.percent()).append("%\n");
        if (!ot.reasons.isEmpty()) {
            b.append("## Why some failed\n- ").append(ot.failures()).append('\n');
        }
        java.util.ArrayList<Campaign.Item> items = new java.util.ArrayList<Campaign.Item>();
        for (Campaign camp : all) {
            for (Campaign.Item it : camp.items) {
                if (it.at >= now - 30L * 86_400_000L) {
                    items.add(it);
                }
            }
        }
        items.sort((a, later) -> Long.compare(later.at, a.at));
        b.append("## Posts\n");
        if (items.isEmpty()) {
            b.append("- Nothing in the last 30 days.\n");
        }
        for (int i = 0; i < items.size() && i < 8; i++) {
            Campaign.Item it = items.get(i);
            String words = it.text == null ? "" : it.text.replace('\n', ' ').trim();
            if (words.length() > 80) {
                words = words.substring(0, 80).trim() + "…";
            }
            b.append("- ").append(it.state == null ? "planned" : it.state.name().toLowerCase(Locale.ROOT));
            if (it.network != null && !it.network.isEmpty()) {
                b.append(" · ").append(it.network);
            }
            if (!words.isEmpty()) {
                b.append(" · ").append(words);
            }
            b.append('\n');
        }
        return b.toString();
    }

    private static String today(Context c) {
        String said = ai.ibiko.social.campaign.Digest.compose(
                CampaignRunner.store(c).all(),
                ai.ibiko.social.campaign.LeadSender.store(c).all(),
                CampaignRunner.results(c),
                System.currentTimeMillis(), TimeZone.getDefault());
        StringBuilder b = new StringBuilder("# Today\n");
        if (said == null || said.trim().isEmpty()) {
            b.append("A quiet day.\n- Nothing to report.\n");
            return b.toString();
        }
        b.append("What the campaigns did\n## The day\n");
        for (String line : said.split("\n")) {
            String t = line.trim();
            if (!t.isEmpty()) {
                b.append("- ").append(t).append('\n');
            }
        }
        return b.toString();
    }

    private static String clients(Context c) {
        List<Brand> all = CampaignRunner.brands(c).all();
        long fees = 0;
        int n = 0;
        for (Brand brand : all) {
            if (brand.client) {
                n++;
                fees += brand.fee;
            }
        }
        StringBuilder b = new StringBuilder("# Clients\nBusinesses you run, and this month\n");
        b.append("|Clients|").append(n).append('\n');
        b.append("|They pay|").append(Sales.naira(fees)).append('\n');
        Brand cur = CampaignRunner.brands(c).current();
        if (cur == null && !all.isEmpty()) {
            cur = all.get(0);
        }
        b.append("## This month\n");
        if (cur == null) {
            b.append("- No business yet.\n");
            return b.toString();
        }
        ClientReport r = ClientReport.build(cur,
                CampaignRunner.store(c).all(),
                CampaignRunner.sales(c).all(),
                CustomerStore.of(c).all(),
                DealStore.of(c).all(),
                ClientReport.monthStart(System.currentTimeMillis(), 0, TimeZone.getDefault()),
                TimeZone.getDefault());
        String who = cur.name == null || cur.name.trim().isEmpty() ? "Your business" : cur.name.trim();
        for (String line : r.text(who).split("\n")) {
            String t = line.trim();
            if (!t.isEmpty()) {
                b.append("- ").append(t).append('\n');
            }
        }
        return b.toString();
    }
}
