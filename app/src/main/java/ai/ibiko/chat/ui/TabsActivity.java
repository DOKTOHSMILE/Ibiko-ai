package ai.ibiko.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import java.util.Arrays;

/**
 * The marketing app's one screen: a pager of the five tabs (Home, Calendar, Create, Inbox, Results) above the bottom
 * bar. A tab switches the page in place; no new screen is opened. Each tab's old screen name (HomeActivity …) is
 * this screen opened on that tab, so links from elsewhere still land on the right page.
 */
public class TabsActivity extends AppCompatActivity {
    /** The tab to show, by its name in {@link TabBar#TABS}. */
    public static final String EXTRA_TAB = "ibiko_tab";

    private final TabPage[] pages = new TabPage[TabBar.TABS.length];
    private ViewPager2 pager;
    private LinearLayout root;
    private View bar;
    private Bundle saved;
    private String current;
    /** The tab this screen was opened for (its own page closes the screen). */
    private String openedFor;
    /** Only Home holds the pager of tabs; any other of these screens, opened from somewhere, stands alone. */
    private boolean solo;

    /** The tab a screen opens on when the intent names none. */
    protected String startTab() {
        return TabBar.HOME;
    }

    /** A new page for a tab. */
    protected TabPage newPage(String tab) {
        switch (tab) {
            case TabBar.CALENDAR: return new CalendarActivity.Page(this);
            case TabBar.CREATE: return new CampaignWizardActivity.Page(this);
            case TabBar.INBOX: return new InboxActivity.Page(this);
            case TabBar.RESULTS: return new LibraryActivity.Page(this);
            default: return new HomeActivity.Page(this);
        }
    }

    static int index(String tab) {
        int i = Arrays.asList(TabBar.TABS).indexOf(tab);
        return Math.max(0, i);
    }

    private String asked(Intent i) {
        String t = i == null ? null : i.getStringExtra(EXTRA_TAB);
        return t != null && Arrays.asList(TabBar.TABS).contains(t) ? t : startTab();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        saved = savedInstanceState;
        openedFor = asked(getIntent());
        current = savedInstanceState != null && savedInstanceState.getString("tab_now") != null
                ? savedInstanceState.getString("tab_now") : openedFor;
        // the frame (the pager) is res/layout/screen_tabs.xml; the bottom bar is added under it
        root = (LinearLayout) getLayoutInflater().inflate(ai.ibiko.R.layout.screen_tabs, null, false);
        root.setBackgroundColor(Ui.BG);
        solo = !(this instanceof HomeActivity);
        if (solo) { // a screen of its own, outside Home's pager: just this page and a back arrow in its header, no tabs
            current = openedFor;
            root.removeView(root.findViewById(ai.ibiko.R.id.tabs_pager));
            View v = page(current).view;
            root.addView(v, new LinearLayout.LayoutParams(-1, 0, 1f));
            setContentView(root);
            Ui.fitInsets(root);
            return;
        }
        pager = root.findViewById(ai.ibiko.R.id.tabs_pager);
        pager.setUserInputEnabled(false); // tabs switch from the bar: the pages have their own sideways gestures (drag a post)
        // pages are built when first opened (not all at launch) and kept by this screen, so switching back is instant
        pager.setAdapter(new FragmentStateAdapter(this) {
            @NonNull
            @Override
            public Fragment createFragment(int position) {
                return PageFragment.of(position);
            }

            @Override
            public int getItemCount() {
                return TabBar.TABS.length;
            }
        });
        page(current); // the first page is built at once
        bar = TabBar.make(this, current);
        root.addView(bar);
        setContentView(root);
        Ui.fitInsets(root);
        // a pager measured too tall draws its page under the tab bar; keep it in the space above the bar
        root.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (pager == null || bar == null || bar.getTop() <= pager.getTop()) {
                return;
            }
            int space = bar.getTop() - pager.getTop();
            if (space > 0 && pager.getHeight() != space) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) pager.getLayoutParams();
                lp.height = space;
                lp.weight = 0;
                pager.setLayoutParams(lp);
            }
        });
        pager.setCurrentItem(index(current), false);
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!TabBar.HOME.equals(current) && !current.equals(openedFor)) {
                    showTab(TabBar.HOME);
                } else if (TabBar.HOME.equals(current)) {
                    moveTaskToBack(true); // Home is the app's first screen: Back leaves Ibiko, as on any app's home
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    /** The page for a tab, built the first time it is asked for. */
    TabPage page(String tab) {
        int i = solo ? 0 : index(tab); // a screen of its own holds only its page
        if (pages[i] == null) {
            TabPage p = newPage(solo ? openedFor : TabBar.TABS[i]);
            pages[i] = p;
            p.onCreate(saved == null ? null : saved.getBundle("page_" + i));
            if (p.view == null) {
                p.view = new View(this);
            }
            p.view = refreshable(p);
        }
        return pages[i];
    }

    /**
     * The page inside a drag-to-refresh holder: pulled down from its top, the page redraws what may have changed
     * (the same as coming back to it). It only starts when the page's own list is already at its top.
     */
    View refreshable(final TabPage p) {
        final androidx.swiperefreshlayout.widget.SwipeRefreshLayout pull =
                new androidx.swiperefreshlayout.widget.SwipeRefreshLayout(this);
        pull.setTag("pull_refresh");
        pull.setColorSchemeColors(Ui.ACCENT);
        pull.setProgressBackgroundColorSchemeColor(Ui.CARD);
        final View inner = p.view;
        if (inner.getParent() instanceof ViewGroup) {
            ((ViewGroup) inner.getParent()).removeView(inner);
        }
        pull.addView(inner, new ViewGroup.LayoutParams(-1, -1));
        pull.setOnChildScrollUpCallback((parent, child) -> scrolledDown(inner));
        pull.setOnRefreshListener(() -> {
            try {
                p.onResume();
            } finally {
                pull.postDelayed(() -> pull.setRefreshing(false), 400);
            }
        });
        return pull;
    }

    /** Whether any shown list in {@code v} is scrolled away from its top (then a drag scrolls it, not refreshes). */
    static boolean scrolledDown(View v) {
        if (v == null || !v.isShown()) {
            return false;
        }
        if (v.canScrollVertically(-1)) {
            return true;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (scrolledDown(g.getChildAt(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The built page of this kind (for tests and links), building it when needed. */
    @SuppressWarnings("unchecked")
    public <T extends TabPage> T page(Class<T> kind) {
        for (String t : TabBar.TABS) {
            TabPage p = page(t);
            if (kind.isInstance(p)) {
                return (T) p;
            }
        }
        return null;
    }

    /** The tab an intent opens when it is a plain link to one of the tab screens, or null. */
    String tabFor(Intent i) {
        if (i == null || i.getComponent() == null || !getPackageName().equals(i.getComponent().getPackageName())) {
            return null;
        }
        String cls = i.getComponent().getClassName();
        Bundle x = i.getExtras();
        java.util.Set<String> keys = x == null ? java.util.Collections.<String>emptySet() : x.keySet();
        String asked = i.getStringExtra(EXTRA_TAB);
        if (cls.equals(HomeActivity.class.getName())) {
            return asked != null ? asked : keys.isEmpty() ? TabBar.HOME : null;
        }
        if (cls.equals(LibraryActivity.class.getName())) {
            return keys.size() == 1 && LibraryActivity.RESULTS.equals(i.getStringExtra(LibraryActivity.EXTRA_TAB)) ? TabBar.RESULTS : null;
        }
        if (!keys.isEmpty()) {
            return null; // opened with its own details (a campaign to edit …): its own screen
        }
        if (cls.equals(CalendarActivity.class.getName())) {
            return TabBar.CALENDAR;
        }
        if (cls.equals(InboxActivity.class.getName())) {
            return TabBar.INBOX;
        }
        return null;
    }

    String current() {
        return current;
    }

    /** Shows a tab's page in place and lights its button. */
    void showTab(String tab) {
        if (TabBar.CREATE.equals(tab)) { // not a page here: its own screen
            startActivity(TabBar.create(this));
            return;
        }
        if (solo) { // another tab lives in Home's pager
            startActivity(TabBar.intent(this, tab));
            return;
        }
        current = TabBar.TABS[index(tab)];
        page(current);
        pager.setCurrentItem(index(current), false);
        View fresh = TabBar.make(this, current);
        int at = root.indexOfChild(bar);
        root.removeView(bar);
        root.addView(fresh, at);
        bar = fresh;
        page(current).onResume();
    }

    /** Whether a page gets a back arrow: only on a screen of its own, never as a tab in Home's pager. */
    boolean closable(TabPage p) {
        return solo && p.tab.equals(openedFor);
    }

    /** A page asked to close: the screen opened for it closes; a tab of the app goes back to Home, starting fresh. */
    void closePage(TabPage p) {
        int i = index(p.tab);
        if (p.tab.equals(openedFor)) {
            finish();
            return;
        }
        View old = p.view;
        ViewGroup holder = old != null && old.getParent() instanceof ViewGroup ? (ViewGroup) old.getParent() : null;
        pages[i] = null;
        TabPage fresh = page(p.tab); // from the start
        if (holder != null) {
            holder.removeView(old);
            fresh.view.setLayoutParams(new ViewGroup.LayoutParams(-1, -1));
            holder.addView(fresh.view);
        }
        showTab(TabBar.HOME);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!solo && intent != null && intent.getStringExtra(EXTRA_TAB) != null) {
            showTab(asked(intent));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        page(current).onResume();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("tab_now", current);
        for (int i = 0; i < pages.length; i++) {
            if (pages[i] != null) {
                Bundle b = new Bundle();
                pages[i].onSaveInstanceState(b);
                out.putBundle("page_" + i, b);
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        for (TabPage p : pages) {
            if (p != null) {
                p.onActivityResult(request, result, data);
            }
        }
    }

    /** A pager page: shows the host's page for its tab (kept by the host, so it survives the fragment). */
    public static final class PageFragment extends Fragment {
        static PageFragment of(int position) {
            PageFragment f = new PageFragment();
            Bundle b = new Bundle();
            b.putInt("position", position);
            f.setArguments(b);
            return f;
        }

        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
            int at = getArguments() == null ? 0 : getArguments().getInt("position");
            View v = ((TabsActivity) requireActivity()).page(TabBar.TABS[at]).view;
            if (v.getParent() instanceof ViewGroup) {
                ((ViewGroup) v.getParent()).removeView(v); // the same page, shown again
            }
            v.setLayoutParams(new ViewGroup.LayoutParams(-1, -1));
            return v;
        }

        @Override
        public void onDestroyView() {
            View v = getView();
            super.onDestroyView();
            if (v != null && v.getParent() instanceof ViewGroup) {
                ((ViewGroup) v.getParent()).removeView(v);
            }
        }
    }
}
