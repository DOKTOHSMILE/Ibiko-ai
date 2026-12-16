package ai.ibiko.chat.ui;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;

/**
 * The one top bar of the four tabs (res/layout/top_bar.xml): the page's name, the business being worked on (tap to
 * switch), the AI model, Ibiko's chat and the menu. Every tab has it, so the menu is never a trip back to Home away.
 */
final class TopBar {
    /** The menu: everything that isn't one of the tabs, so no screen is out of reach from any tab. */
    static final String[] MENU = {"Deals", "Clients and reports", "Catalog", "Your business", "Settings"};

    private final TabPage page;
    private final TextView business;
    private final Runnable switched;
    private TextView count;
    private android.widget.ImageView bell;

    private TopBar(TabPage page, TextView business, Runnable switched) {
        this.page = page;
        this.business = business;
        this.switched = switched;
    }

    /**
     * Styles and wires the bar inside {@code root}. {@code switched} runs after the business changes (the page
     * redraws for it). A page opened on its own gets a back arrow before its name.
     */
    static TopBar bind(TabPage page, View root, String title, Runnable switched) {
        LinearLayout head = root.findViewById(ai.ibiko.R.id.page_head);
        TextView name = Ui.look(root.findViewById(ai.ibiko.R.id.page_title), 19, Ui.TEXT, true);
        name.setText(title);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView business = Ui.look(root.findViewById(ai.ibiko.R.id.home_business), 13, Ui.TEXT, true);
        android.graphics.drawable.Drawable chevron = page.getDrawable(ai.ibiko.R.drawable.ic_chevron_down).mutate();
        chevron.setTint(Ui.SUB);
        chevron.setBounds(0, 0, Ui.dp(page, 16), Ui.dp(page, 16));
        business.setCompoundDrawablesRelative(null, null, chevron, null);
        business.setCompoundDrawablePadding(Ui.dp(page, 6));
        Ui.capsule(business);
        TopBar bar = new TopBar(page, business, switched);
        business.setOnClickListener(v -> bar.switchBusiness());
        // the AI model that plans the marketing: one tap to change it
        TextView model = ModelPicker.pill(page, page.host);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, Ui.dp(page, Toolbar.TARGET_DP));
        ml.rightMargin = Ui.dp(page, 2);
        head.addView(model, head.indexOfChild(business) + 1, ml);
        TextView more = Ui.look(root.findViewById(ai.ibiko.R.id.home_menu), 22, Ui.TEXT, true);
        more.setOnClickListener(bar::menu);
        // Ibiko's chat, one tap from every tab's top bar
        android.widget.ImageView chat = Ui.iconLook(root.findViewById(ai.ibiko.R.id.home_chat), Ui.ACCENT);
        chat.setOnClickListener(v -> open(page, "Chat with Ibiko"));
        // notifications, one tap from every tab, with the number not yet read
        android.widget.ImageView bell = Ui.iconLook(root.findViewById(ai.ibiko.R.id.home_notices), Ui.TEXT);
        bell.setOnClickListener(v -> open(page, "Notifications"));
        bar.count = root.findViewById(ai.ibiko.R.id.home_notices_count);
        bar.bell = bell;
        if (page.host.closable(page)) { // a page opened on its own: a back arrow before its name
            head.setPadding(Ui.dp(page, 4), head.getPaddingTop(), head.getPaddingRight(), head.getPaddingBottom());
            head.addView(Ui.back(page, v -> page.finish()), 0);
        }
        bar.showBusiness();
        return bar;
    }

    /** The bell's number: notifications not yet read ("9+" past nine), hidden when all are read. */
    void showNotices() {
        if (count == null) {
            return;
        }
        int n = ai.ibiko.main.Notices.unread(page);
        count.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        count.setText(badge(n));
        count.setTextColor(0xFFFFFFFF);
        count.setBackground(Ui.round(page, 0xFFE5484D, 0, 9));
        bell.setContentDescription(n > 0 ? "Notifications, " + n + " unread" : "Notifications");
    }

    /** The badge's words for {@code n} unread notifications. */
    static String badge(int n) {
        return n <= 0 ? "" : n > 9 ? "9+" : String.valueOf(n);
    }

    /** The business being worked on; tapping it switches to another or adds one. Call when the page shows again. */
    void showBusiness() {
        showNotices();
        Brand b = CampaignRunner.brands(page).current();
        business.setVisibility(b == null ? View.GONE : View.VISIBLE);
        if (b != null) {
            String name = b.name.trim().isEmpty() ? "My business" : b.name.trim();
            business.setText(name);
            business.setContentDescription("Business: " + name + ". Switch business");
        }
    }

    void switchBusiness() {
        final List<Brand> all = CampaignRunner.brands(page).all();
        Brand now = CampaignRunner.brands(page).current();
        String[] names = new String[all.size() + 1];
        int current = -1;
        for (int i = 0; i < all.size(); i++) {
            names[i] = all.get(i).name.trim().isEmpty() ? "My business" : all.get(i).name.trim();
            if (now != null && now.id.equals(all.get(i).id)) {
                current = i;
            }
        }
        names[all.size()] = "+ Add a business";
        Choice.show(page, "Which business?", names, current, w -> {
            if (w == all.size()) {
                page.startActivity(new Intent(page, BusinessSetupActivity.class).putExtra(BusinessSetupActivity.EXTRA_NEW, true));
                return;
            }
            try {
                CampaignRunner.brands(page).use(all.get(w).id);
            } catch (java.io.IOException e) {
                android.widget.Toast.makeText(page, "Couldn't switch.", android.widget.Toast.LENGTH_SHORT).show();
            }
            showBusiness();
            if (switched != null) {
                switched.run();
            }
        });
    }

    void menu(View anchor) {
        android.widget.PopupMenu m = new android.widget.PopupMenu(anchor.getContext(), anchor);
        for (int i = 0; i < MENU.length; i++) {
            m.getMenu().add(0, i, i, MENU[i]);
        }
        m.setOnMenuItemClickListener(item -> {
            open(page, MENU[item.getItemId()]);
            return true;
        });
        m.show();
    }

    /** Opens one of the menu's items (or the chat, or the media library) by its name. */
    static void open(Context c, String item) {
        Class<?> to;
        switch (item) {
            case "Chat with Ibiko":
                c.startActivity(new Intent(c, ai.ibiko.MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                return;
            case "Library":
                c.startActivity(LibraryActivity.intent(c, LibraryActivity.MEDIA));
                return;
            case "Today's posts": to = TodayActivity.class; break;
            case "Campaigns": to = CampaignsActivity.class; break;
            case "Catalog": to = CatalogActivity.class; break;
            case "Deals": to = DealsActivity.class; break;
            case "Clients and reports": to = ClientsActivity.class; break;
            case "Notifications": to = NotificationsActivity.class; break;
            case "Your business": to = BusinessSetupActivity.class; break;
            case "Social accounts": to = SettingsSocialActivity.class; break;
            case "Autopilot and limits": to = SettingsAutonomyActivity.class; break;
            case "Payments": to = PaymentsActivity.class; break;
            default: to = SettingsActivity.class; break;
        }
        c.startActivity(new Intent(c, to));
    }
}
