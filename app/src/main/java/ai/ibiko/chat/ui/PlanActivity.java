package ai.ibiko.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import ai.ibiko.marketing.MarketingMemory;
import ai.ibiko.marketing.RegionBrief;
import ai.ibiko.marketing.ResearchAgent;
import ai.ibiko.marketing.StrategyPlanner;

/**
 * The plan, opened from the chat ("show my plan") or Home: the strategy to approve or change, what Ibiko knows about
 * the market (verified and assumed), and a button that researches the lead product on the web.
 */
public final class PlanActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        draw();
    }

    private LinearLayout body;
    private boolean researching;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4));
        ImageView close = Ui.icon(this, ai.ibiko.R.drawable.ic_arrow_back, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        close.setContentDescription("Back");
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        close.setOnClickListener(v -> finish());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        head.addView(Ui.text(this, "Your plan", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, TabBar.HOME);
        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    void draw() {
        body.removeAllViews();
        final StrategyPlanner.Strategy s = PlanCard.strategy(this);
        if (s == null) {
            body.addView(Cards.emptyState(this, "No goal yet", "Tell Ibiko what you sell and what you want this month,"
                    + " and it plans how to get there.", "Set up my business",
                    v -> startActivity(new Intent(this, BusinessSetupActivity.class))), Ui.wide(this, 12));
            return;
        }
        boolean waiting = PlanCard.waiting(this, s);
        LinearLayout card = Cards.actionCard(this, waiting ? "Plan to approve" : "Approved plan", s.card(), null, null);
        LinearLayout buttons = new LinearLayout(this);
        if (waiting) {
            TextView yes = Ui.button(this, "Approve", true);
            yes.setTag("plan_approve");
            yes.setOnClickListener(v -> {
                PlanCard.approve(this, s);
                startActivity(TabBar.intent(this, TabBar.CREATE));
            });
            buttons.addView(yes, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        TextView change = Ui.button(this, "Change", !waiting);
        change.setTag("plan_change");
        change.setOnClickListener(v -> startActivity(new Intent(this, BusinessSetupActivity.class)));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
        cl.leftMargin = waiting ? Ui.dp(this, 8) : 0;
        buttons.addView(change, cl);
        card.addView(buttons, Ui.wide(this, 10));
        body.addView(card, Ui.wide(this, 12));

        // what Ibiko knows about the market, and a look on the web for the lead product
        String city = getSharedPreferences(BusinessSetupActivity.PREFS, MODE_PRIVATE).getString(BusinessSetupActivity.CITY, "");
        String brief = RegionBrief.text(RegionBrief.of(city, System.currentTimeMillis(), MarketingMemory.of(this).all()));
        final String product = s.push.isEmpty() ? "" : s.push.get(0).product.name;
        LinearLayout market = Cards.actionCard(this, "What we know about your market", brief, null, null);
        if (!product.isEmpty()) {
            TextView look = Ui.button(this, researching ? "Researching…" : "Research " + product + " online", false);
            look.setTag("plan_research");
            look.setEnabled(!researching);
            look.setOnClickListener(v -> research(product, city));
            market.addView(look, Ui.wide(this, 10));
        }
        body.addView(market, Ui.wide(this, 12));
    }

    /** Looks up the product on the web off the main thread, keeps what it finds as assumed, then redraws. */
    private void research(final String product, final String city) {
        researching = true;
        draw();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            final ai.ibiko.net.WebSearch.Settings web = new ai.ibiko.connect.ConnectorStore(app).webSearch();
            ResearchAgent.Findings f = ResearchAgent.run(product, city,
                    (q, most) -> ai.ibiko.net.WebSearch.search(q, ai.ibiko.connect.Connectors.https(), web, most),
                    System.currentTimeMillis());
            MarketingMemory memory = MarketingMemory.of(app);
            for (MarketingMemory.Fact fact : f.facts) {
                try {
                    memory.learn(fact);
                } catch (java.io.IOException ignored) {
                    // shown below even when it couldn't be kept
                }
            }
            runOnUiThread(() -> {
                researching = false;
                if (isFinishing()) {
                    return;
                }
                draw();
                android.widget.Toast.makeText(this, f.facts.isEmpty() ? f.text() : "Found " + f.facts.size()
                        + (f.facts.size() == 1 ? " thing" : " things") + "; marked assumed until you check them.",
                        android.widget.Toast.LENGTH_LONG).show();
            });
        }, "plan-research").start();
    }

    /** Whether a chat message asks for the marketing plan ("show my plan", "make me a marketing plan"). */
    public static boolean asked(String message) {
        String m = message == null ? "" : message.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[.!?]+$", "");
        return m.matches("(?:please )?(?:show|open|see|make|give|create|build|plan)(?: me)?(?: my| a| the| our)?"
                + "(?: marketing| business| sales)? (?:plan|strategy)(?: for (?:me|my business|this month))?")
                || m.matches("(?:what(?:'s| is) )(?:my|our|the) (?:marketing |business )?(?:plan|strategy)");
    }
}
