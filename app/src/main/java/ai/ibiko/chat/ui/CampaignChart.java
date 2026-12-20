package ai.ibiko.chat.ui;

import android.content.Context;
import android.view.View;

import com.github.mikephil.charting.charts.CombinedChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.CombinedData;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.Results;

/**
 * A campaign's numbers as charts (MPAndroidChart): posts each day (out, still to go, didn't go out) as stacked bars,
 * and what people did with them each day (reactions and comments as stacked bars, views as a line on its own axis),
 * plus the same by network. Pinch to zoom, drag to scroll, tap a bar for its numbers.
 */
public final class CampaignChart {
    static final int OUT = 0xFF2E9E5B, PLANNED = 0x669E9E9E, FAILED = 0xFFD64545, REACT = 0xFF3F7EE8, TALK = 0xFFF0A030;

    /** The owner's choice of chart, kept: curved lines, or stacked bars (false). */
    static final String CURVES = "campaign_chart_curves";

    private CampaignChart() {
    }

    /** One day's (or one network's) numbers. */
    static final class Row {
        String label = "";
        int out, planned, failed, views, reactions, talk;
    }

    /** The campaign's posts by day, in order, with what each day's posts got. Quiet days stay, so a gap is not hidden. */
    static List<Row> days(Campaign c, Results r, TimeZone zone) {
        Map<String, Row> m = new LinkedHashMap<String, Row>();
        java.text.SimpleDateFormat label = new java.text.SimpleDateFormat("d MMM", java.util.Locale.US);
        java.text.SimpleDateFormat key = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        label.setTimeZone(zone);
        key.setTimeZone(zone);
        if (c.items == null || c.items.isEmpty()) {
            return new ArrayList<Row>();
        }
        long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
        for (Campaign.Item it : c.items) {
            if (it.at < min) {
                min = it.at;
            }
            if (it.at > max) {
                max = it.at;
            }
        }
        java.util.Calendar cal = java.util.Calendar.getInstance(zone);
        cal.setTimeInMillis(min);
        String last = key.format(new java.util.Date(max));
        for (int guard = 0; guard < 800; guard++) {
            String k = key.format(cal.getTime());
            Row row = new Row();
            row.label = label.format(cal.getTime());
            m.put(k, row);
            if (k.equals(last)) {
                break;
            }
            cal.add(java.util.Calendar.DATE, 1);
        }
        List<Campaign.Item> inOrder = new ArrayList<Campaign.Item>(c.items);
        inOrder.sort((x, y) -> Long.compare(x.at, y.at));
        for (Campaign.Item it : inOrder) {
            add(m, key.format(new java.util.Date(it.at)), it, r);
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

    /** A curved line with a light fill under it, for one series. */
    private static LineDataSet curve(List<Entry> points, String name, int color, YAxis.AxisDependency axis) {
        LineDataSet line = new LineDataSet(points, name);
        line.setMode(LineDataSet.Mode.CUBIC_BEZIER);
        line.setCubicIntensity(0.2f);
        line.setColor(color);
        line.setCircleColor(color);
        line.setCircleRadius(2.5f);
        line.setDrawCircleHole(false);
        line.setLineWidth(2.2f);
        line.setDrawFilled(true);
        line.setFillColor(color);
        line.setFillAlpha(40);
        line.setDrawValues(false);
        line.setAxisDependency(axis);
        return line;
    }

    /** The chart for these rows as stacked bars. */
    static CombinedChart chart(Context ctx, List<Row> rows, boolean people) {
        return chart(ctx, rows, people, false);
    }

    /**
     * The chart for these rows: {@code people}, what people did; else the posts themselves. {@code curves}: each series
     * a curved line with a light fill, in place of stacked bars.
     */
    static CombinedChart chart(Context ctx, List<Row> rows, boolean people, boolean curves) {
        CombinedChart ch = new CombinedChart(ctx);
        List<String> labels = new ArrayList<String>();
        List<BarEntry> bars = new ArrayList<BarEntry>();
        List<Entry> views = new ArrayList<Entry>();
        StringBuilder d = new StringBuilder(people ? "What people did, " : "Posts, ");
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            labels.add(r.label);
            bars.add(new BarEntry(i, people ? new float[]{r.reactions, r.talk} : new float[]{r.out, r.planned, r.failed}));
            views.add(new Entry(i, r.views));
            d.append(r.label).append(": ").append(people ? r.views + " views, " + r.reactions + " reactions, " + r.talk + " comments"
                    : r.out + " out, " + r.planned + " to go, " + r.failed + " didn't go out").append("; ");
        }
        ch.setContentDescription(d.toString());
        BarDataSet set = new BarDataSet(bars, "");
        set.setColors(people ? new int[]{REACT, TALK} : new int[]{OUT, PLANNED, FAILED});
        set.setStackLabels(people ? new String[]{"Reactions", "Comments & shares"} : new String[]{"Out", "To go", "Didn't go out"});
        set.setDrawValues(false);
        set.setAxisDependency(YAxis.AxisDependency.LEFT);
        BarData bd = new BarData(set);
        bd.setBarWidth(0.6f);
        CombinedData data = new CombinedData();
        boolean anyViews = false;
        for (Row r : rows) {
            anyViews |= r.views > 0;
        }
        LineData lines = new LineData();
        if (curves) {
            String[] names = people ? new String[]{"Reactions", "Comments & shares"} : new String[]{"Out", "To go", "Didn't go out"};
            int[] colors = people ? new int[]{REACT, TALK} : new int[]{OUT, 0xFF9E9E9E, FAILED};
            for (int k = 0; k < names.length; k++) {
                List<Entry> pts = new ArrayList<Entry>();
                for (int i = 0; i < rows.size(); i++) {
                    Row r = rows.get(i);
                    int v = people ? (k == 0 ? r.reactions : r.talk) : (k == 0 ? r.out : k == 1 ? r.planned : r.failed);
                    pts.add(new Entry(i, v));
                }
                lines.addDataSet(curve(pts, names[k], colors[k], YAxis.AxisDependency.LEFT));
            }
        } else {
            data.setData(bd);
        }
        if (people && anyViews) {
            lines.addDataSet(curve(views, "Views", Ui.TEXT, YAxis.AxisDependency.RIGHT));
        }
        if (lines.getDataSetCount() > 0) {
            data.setData(lines);
        }
        ch.setDrawOrder(new CombinedChart.DrawOrder[]{CombinedChart.DrawOrder.BAR, CombinedChart.DrawOrder.LINE});
        ch.setData(data);
        ch.getDescription().setEnabled(false);
        ch.setNoDataText("Nothing to show yet");
        ch.setNoDataTextColor(Ui.SUB);
        ch.setDrawGridBackground(false);
        ch.setScaleYEnabled(false); // pinch widens the days, the counts stay readable
        ch.setDoubleTapToZoomEnabled(false);
        ch.getLegend().setTextColor(Ui.SUB);
        ch.getLegend().setWordWrapEnabled(true);
        XAxis x = ch.getXAxis();
        x.setPosition(XAxis.XAxisPosition.BOTTOM);
        x.setValueFormatter(new IndexAxisValueFormatter(labels));
        x.setGranularity(1f);
        x.setAxisMinimum(-0.5f);
        x.setAxisMaximum(rows.size() - 0.5f);
        x.setDrawGridLines(false);
        x.setTextColor(Ui.SUB);
        x.setLabelCount(Math.min(rows.size(), 7));
        YAxis left = ch.getAxisLeft();
        left.setAxisMinimum(0f);
        left.setGranularity(1f);
        left.setTextColor(Ui.SUB);
        left.setGridColor(0x22888888);
        YAxis right = ch.getAxisRight();
        right.setEnabled(people && anyViews);
        right.setAxisMinimum(0f);
        right.setTextColor(Ui.SUB);
        right.setDrawGridLines(false);
        if (rows.size() > 10) {
            ch.setVisibleXRangeMaximum(10f); // a long campaign scrolls, its newest days in view
            ch.moveViewToX(rows.size());
        }
        ch.setMinimumHeight(Ui.dp(ctx, 200));
        return ch;
    }

    /** A titled card with the chart; the chart's own legend is its key. */
    static View card(Context ctx, String title, List<Row> rows, boolean people) {
        android.widget.LinearLayout card = new android.widget.LinearLayout(ctx);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        card.setBackground(Ui.round(ctx, Ui.SURFACE, 0, 18));
        int pad = Ui.dp(ctx, 14);
        card.setPadding(pad, pad, pad, pad);
        android.widget.LinearLayout head = new android.widget.LinearLayout(ctx);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        head.addView(Ui.text(ctx, title, 13, Ui.SUB, true), new android.widget.LinearLayout.LayoutParams(0, -2, 1f));
        final android.content.SharedPreferences prefs = ctx.getSharedPreferences("ibiko", Context.MODE_PRIVATE);
        final boolean[] curves = {prefs.getBoolean(CURVES, false)};
        final android.widget.TextView flip = Ui.text(ctx, curves[0] ? "Stacked bars" : "Curved lines", 13, Ui.ACCENT, true);
        int fp = Ui.dp(ctx, 8);
        flip.setPadding(fp, fp, fp, fp);
        flip.setContentDescription("Show as " + flip.getText());
        head.addView(flip);
        card.addView(head);
        final android.widget.FrameLayout holder = new android.widget.FrameLayout(ctx);
        holder.addView(chart(ctx, rows, people, curves[0]));
        card.addView(holder, new android.widget.LinearLayout.LayoutParams(-1, Ui.dp(ctx, 220)));
        flip.setOnClickListener(v -> {
            curves[0] = !curves[0];
            prefs.edit().putBoolean(CURVES, curves[0]).apply(); // every chart keeps the owner's choice
            flip.setText(curves[0] ? "Stacked bars" : "Curved lines");
            flip.setContentDescription("Show as " + flip.getText());
            holder.removeAllViews();
            holder.addView(chart(ctx, rows, people, curves[0]));
        });
        return card;
    }
}
