package ai.ibiko.chat.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * A report drawn in the chat, not on its own screen. Any report uses the same card: a title, a line under it, a row of
 * figures, then named sections of lines. The words are the message body:
 * <pre>
 * # Title
 * one line under the title
 * |Figure|12
 * ## Section
 * - a line
 * </pre>
 */
public final class ReportCard {
    private ReportCard() {
    }

    /** The card for {@code body}. */
    public static View make(Context c, String body) {
        Ui.init(c);
        Parsed p = parse(body);
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(c, 14);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(Ui.round(c, Ui.SURFACE, Ui.BORDER, 16));
        card.setTag("report_card");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(c, 8);
        card.setLayoutParams(lp);
        TextView title = Ui.text(c, p.title.isEmpty() ? "Report" : p.title, 16, Ui.TEXT, true);
        title.setTag("report_title");
        card.addView(title);
        if (!p.subtitle.isEmpty()) {
            card.addView(Ui.text(c, p.subtitle, 13, Ui.SUB, false), Ui.wide(c, 4));
        }
        if (!p.stats.isEmpty()) {
            LinearLayout row = new LinearLayout(c);
            row.setTag("report_stats");
            for (int i = 0; i < p.stats.size() && i < 4; i++) {
                String[] s = p.stats.get(i);
                LinearLayout cell = new LinearLayout(c);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setPadding(0, Ui.dp(c, 8), Ui.dp(c, 8), 0);
                cell.addView(Ui.text(c, s[1], 18, Ui.TEXT, true));
                cell.addView(Ui.text(c, s[0], 12, Ui.SUB, false));
                row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            card.addView(row, Ui.wide(c, 6));
        }
        for (Section section : p.sections) {
            if (!section.name.isEmpty()) {
                card.addView(Ui.text(c, section.name, 13, Ui.ACCENT, true), Ui.wide(c, 10));
            }
            for (String line : section.lines) {
                card.addView(Ui.text(c, line, 14, Ui.TEXT, false), Ui.wide(c, 2));
            }
        }
        card.setContentDescription(spoken(p));
        return card;
    }

    /** Title, the line under it, figures (label, value) and sections, read from a report body. */
    static Parsed parse(String body) {
        Parsed p = new Parsed();
        Section cur = null;
        for (String raw : (body == null ? "" : body).split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("|")) {
                String[] bits = line.substring(1).split("\\|", 2);
                p.stats.add(new String[]{bits[0].trim(), bits.length > 1 ? bits[1].trim() : ""});
            } else if (line.startsWith("##")) {
                cur = new Section();
                cur.name = line.substring(2).trim();
                p.sections.add(cur);
            } else if (line.startsWith("#")) {
                p.title = line.substring(1).trim();
            } else if (line.startsWith("- ")) {
                if (cur == null) {
                    cur = new Section();
                    p.sections.add(cur);
                }
                cur.lines.add(line.substring(2).trim());
            } else if (p.subtitle.isEmpty() && p.sections.isEmpty()) {
                p.subtitle = line;
            } else {
                if (cur == null) {
                    cur = new Section();
                    p.sections.add(cur);
                }
                cur.lines.add(line);
            }
        }
        return p;
    }

    private static String spoken(Parsed p) {
        StringBuilder b = new StringBuilder(p.title);
        if (!p.subtitle.isEmpty()) {
            b.append(". ").append(p.subtitle);
        }
        for (String[] s : p.stats) {
            b.append(". ").append(s[0]).append(" ").append(s[1]);
        }
        for (Section section : p.sections) {
            if (!section.name.isEmpty()) {
                b.append(". ").append(section.name);
            }
            for (String line : section.lines) {
                b.append(". ").append(line);
            }
        }
        return b.toString();
    }

    static final class Parsed {
        String title = "", subtitle = "";
        final List<String[]> stats = new ArrayList<String[]>();
        final List<Section> sections = new ArrayList<Section>();
    }

    static final class Section {
        String name = "";
        final List<String> lines = new ArrayList<String>();
    }
}
