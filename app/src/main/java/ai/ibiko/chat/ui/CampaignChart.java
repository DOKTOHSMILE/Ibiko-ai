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
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(getContext(), 170));
    }

    @Override
    protected void onDraw(Canvas cv) {
        int n = Math.max(1, rows.size());
        Context ctx = getContext();
        // room kept for each part, so nothing is drawn over anything else: the caption on top, a gap under it for the
        // views line's dots, the bars, a gap, then the day labels at the bottom
        float side = Ui.dp(ctx, 4), caption = Ui.dp(ctx, 16), headroom = Ui.dp(ctx, 8), gap = Ui.dp(ctx, 6);
        p.setTextSize(Ui.dp(ctx, 10));
        Paint.FontMetrics fm = p.getFontMetrics();
        float textH = fm.descent - fm.ascent;
        float w = getWidth() - 2 * side, h = getHeight();
        float top = caption + headroom, labelH = textH + gap;
        float chartH = Math.max(1, h - labelH - top);
        int max = 1;
        for (Row r : rows) {
            max = Math.max(max, people ? r.reactions + r.talk : r.out + r.planned + r.failed);
        }
        int maxViews = 1;
        for (Row r : rows) {
            maxViews = Math.max(maxViews, r.views);
        }
        float slot = w / n, bar = Math.max(Ui.dp(ctx, 3), Math.min(slot * 0.6f, Ui.dp(ctx, 28)));
        // labels: as many as fit side by side with space between them, measured, never on top of each other
        float widest = 0;
        for (Row r : rows) {
            widest = Math.max(widest, p.measureText(r.label));
        }
        float need = widest + Ui.dp(ctx, 8);
        int every = Math.max(1, (int) Math.ceil(need / Math.max(1f, slot)));
        float radius = Math.min(Ui.dp(ctx, 4), bar / 2);
        float prevX = -1, prevY = -1;
        float base = top + chartH;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            float cx = side + slot * i + slot / 2, x0 = cx - bar / 2;
            int[] parts = people ? new int[]{r.reactions, r.talk} : new int[]{r.out, r.planned, r.failed};
            int[] colors = people ? new int[]{REACT, TALK} : new int[]{OUT, PLANNED, FAILED};
            float y = base;
            p.setStyle(Paint.Style.FILL);
            for (int k = 0; k < parts.length; k++) {
                if (parts[k] <= 0) {
                    continue;
                }
                float hh = chartH * parts[k] / max;
                p.setColor(colors[k]);
                cv.drawRoundRect(new RectF(x0, y - hh, x0 + bar, y), radius, radius, p);
                y -= hh;
            }
            if (people && r.views > 0) {
                // views on their own scale: a line across the days, kept inside the chart's own area
                float vy = top + chartH - chartH * r.views / maxViews;
                p.setColor(Ui.TEXT);
                if (prevX >= 0) {
                    p.setStrokeWidth(Ui.dp(ctx, 1.5f));
                    cv.drawLine(prevX, prevY, cx, vy, p);
                }
                cv.drawCircle(cx, vy, Ui.dp(ctx, 3), p);
                prevX = cx;
                prevY = vy;
            }
            if (i % every == 0) {
                p.setColor(Ui.SUB);
                p.setTextAlign(Paint.Align.CENTER);
                float half = p.measureText(r.label) / 2;
                float lx = Math.max(half, Math.min(getWidth() - half, cx)); // the first and last stay inside the card
                cv.drawText(r.label, lx, h - fm.descent, p);
            }
        }
        p.setColor(Ui.SUB);
        p.setTextAlign(Paint.Align.LEFT);
        String head = people ? "most " + max + (maxViews > 1 ? " \u00B7 views up to " + maxViews : "") : "most " + max + " a day";
        cv.drawText(head, side, -fm.ascent, p);
    }

    /** A titled card with the chart and its key. */
    static View card(Context ctx, String title, List<Row> rows, boolean people) {
        android.widget.LinearLayout card = new android.widget.LinearLayout(ctx);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        card.setBackground(Ui.round(ctx, Ui.SURFACE, 0, 18));
        int pad = Ui.dp(ctx, 14);
        card.setPadding(pad, pad, pad, pad);
        card.addView(Ui.text(ctx, title, 13, Ui.SUB, true));
        card.addView(new CampaignChart(ctx, rows, people), Ui.wide(ctx, 10));
        // the key as one text that wraps between its entries (never inside one) on a narrow screen, not a row that
        // runs off the card
        String[] names = people ? new String[]{"Reactions", "Comments & shares", "Views (line)"} : new String[]{"Out", "To go", "Didn't go out"};
        int[] colors = people ? new int[]{REACT, TALK, Ui.TEXT} : new int[]{OUT, PLANNED, FAILED};
        android.text.SpannableStringBuilder words = new android.text.SpannableStringBuilder();
        for (int i = 0; i < names.length; i++) {
            if (i > 0) {
                words.append("    ");
            }
            int at = words.length();
            words.append("\u25A0\u00A0").append(names[i].replace(' ', '\u00A0'));
            words.setSpan(new android.text.style.ForegroundColorSpan(colors[i]), at, at + 1, 0);
        }
        android.widget.TextView key = Ui.text(ctx, "", 12, Ui.SUB, false);
        key.setText(words);
        key.setLineSpacing(Ui.dp(ctx, 4), 1f);
        card.addView(key, Ui.wide(ctx, 10));
        return card;
    }
}
