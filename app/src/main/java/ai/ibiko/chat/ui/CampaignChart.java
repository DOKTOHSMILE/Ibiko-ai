package ai.ibiko.chat.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.Results;

/**
 * A campaign's numbers as pictures: posts each day (out, still to go, didn't go out) and what people did with them each
 * day (views, reactions, comments and shares), plus the same by network. Drawn here, nothing to load.
 */
public final class CampaignChart extends View {
    static final int OUT = 0xFF2E9E5B, PLANNED = 0x669E9E9E, FAILED = 0xFFD64545, REACT = 0xFF3F7EE8, TALK = 0xFFF0A030;

    /** One day's (or one network's) numbers. */
    static final class Row {
        String label = "";
        int out, planned, failed, views, reactions, talk;
    }

    /** The campaign's posts by day, in order, with what each day's posts got. */
    static List<Row> days(Campaign c, Results r, TimeZone zone) {
        Map<String, Row> m = new LinkedHashMap<String, Row>();
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d MMM", java.util.Locale.US);
        f.setTimeZone(zone);
        List<Campaign.Item> inOrder = new ArrayList<Campaign.Item>(c.items);
        inOrder.sort((x, y) -> Long.compare(x.at, y.at));
        for (Campaign.Item it : inOrder) {
            String key = f.format(new java.util.Date(it.at));
            add(m, key, it, r);
        }
        return new ArrayList<Row>(m.values());
    }

    /** The same, by network. */
    static List<Row> networks(Campaign c, Results r) {
        Map<String, Row> m = new LinkedHashMap<String, Row>();
        for (Campaign.Item it : c.items) {
            add(m, ai.ibiko.social.campaign.CampaignRunner.shown(it.network), it, r);
        }
        return new ArrayList<Row>(m.values());
    }

    private static void add(Map<String, Row> m, String key, Campaign.Item it, Results r) {
        Row row = m.get(key);
        if (row == null) {
            row = new Row();
            row.label = key;
            m.put(key, row);
        }
        if (it.state == Campaign.State.POSTED) {
            row.out++;
            Results.Count n = r == null ? null : r.of(it.id);
            if (n != null) {
                row.views += n.views;
                row.reactions += n.reactions;
                row.talk += n.talk;
            }
        } else if (it.state == Campaign.State.FAILED) {
            row.failed++;
        } else if (it.state == Campaign.State.PLANNED) {
            row.planned++;
        }
    }

    private final List<Row> rows;
    private final boolean people;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** {@code people}: what people did; else the posts themselves. */
    CampaignChart(Context ctx, List<Row> rows, boolean people) {
        super(ctx);
        this.rows = rows;
        this.people = people;
        StringBuilder d = new StringBuilder(people ? "What people did, " : "Posts, ");
        for (Row r : rows) {
            d.append(r.label).append(": ").append(people ? r.views + " views, " + r.reactions + " reactions, " + r.talk + " comments"
                    : r.out + " out, " + r.planned + " to go, " + r.failed + " didn't go out").append("; ");
        }
        setContentDescription(d.toString());
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(getContext(), 150));
    }

    @Override
    protected void onDraw(Canvas cv) {
        int n = Math.max(1, rows.size());
        float w = getWidth(), h = getHeight(), labelH = Ui.dp(getContext(), 18), top = Ui.dp(getContext(), 14);
        float chartH = h - labelH - top;
        int max = 1;
        for (Row r : rows) {
            max = Math.max(max, people ? r.reactions + r.talk : r.out + r.planned + r.failed);
        }
        int maxViews = 1;
        for (Row r : rows) {
            maxViews = Math.max(maxViews, r.views);
        }
        float slot = w / n, bar = Math.min(slot * 0.6f, Ui.dp(getContext(), 28));
        p.setTextSize(Ui.dp(getContext(), 10));
        p.setTextAlign(Paint.Align.CENTER);
        float prevX = -1, prevY = -1;
        int every = Math.max(1, (int) Math.ceil(n / (w / Ui.dp(getContext(), 44)))); // labels that fit
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            float cx = slot * i + slot / 2, x0 = cx - bar / 2, base = top + chartH;
            int[] parts = people ? new int[]{r.reactions, r.talk} : new int[]{r.out, r.planned, r.failed};
            int[] colors = people ? new int[]{REACT, TALK} : new int[]{OUT, PLANNED, FAILED};
            float y = base;
            for (int k = 0; k < parts.length; k++) {
                if (parts[k] <= 0) {
                    continue;
                }
                float hh = chartH * parts[k] / max;
                p.setColor(colors[k]);
                cv.drawRoundRect(new RectF(x0, y - hh, x0 + bar, y), 6, 6, p);
                y -= hh;
            }
            if (people && r.views > 0) {
                // views on their own scale: a line across the days
                float vy = top + chartH - chartH * r.views / maxViews;
                p.setColor(Ui.TEXT);
                cv.drawCircle(cx, vy, Ui.dp(getContext(), 3), p);
                if (prevX >= 0) {
                    p.setStrokeWidth(Ui.dp(getContext(), 1.5f));
                    cv.drawLine(prevX, prevY, cx, vy, p);
                }
                prevX = cx;
                prevY = vy;
            }
            if (i % every == 0) {
                p.setColor(Ui.SUB);
                cv.drawText(r.label, cx, h - Ui.dp(getContext(), 4), p);
            }
        }
        p.setColor(Ui.SUB);
        p.setTextAlign(Paint.Align.LEFT);
        cv.drawText(people ? "most " + max + (maxViews > 1 ? " · views up to " + maxViews : "") : "most " + max + " a day", 0, top - 2, p);
    }

    /** A titled card with the chart and its key. */
    static View card(Context ctx, String title, List<Row> rows, boolean people) {
        android.widget.LinearLayout card = new android.widget.LinearLayout(ctx);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        card.setBackground(Ui.round(ctx, Ui.SURFACE, 0, 18));
        int pad = Ui.dp(ctx, 14);
        card.setPadding(pad, pad, pad, pad);
        card.addView(Ui.text(ctx, title, 13, Ui.SUB, true));
        card.addView(new CampaignChart(ctx, rows, people), Ui.wide(ctx, 8));
        android.widget.LinearLayout key = new android.widget.LinearLayout(ctx);
        String[] names = people ? new String[]{"Reactions", "Comments & shares", "Views (line)"} : new String[]{"Out", "To go", "Didn't go out"};
        int[] colors = people ? new int[]{REACT, TALK, Ui.TEXT} : new int[]{OUT, PLANNED, FAILED};
        for (int i = 0; i < names.length; i++) {
            android.widget.TextView t = Ui.text(ctx, "■ " + names[i] + "   ", 12, colors[i], false);
            key.addView(t);
        }
        card.addView(key, Ui.wide(ctx, 6));
        return card;
    }
}
