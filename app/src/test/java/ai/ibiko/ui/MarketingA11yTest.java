package ai.ibiko.ui;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

import ai.ibiko.chat.ui.AdvertiseActivity;
import ai.ibiko.chat.ui.ExperimentsActivity;
import ai.ibiko.chat.ui.HomeActivity;
import ai.ibiko.chat.ui.InboxActivity;
import ai.ibiko.chat.ui.LocalSearchActivity;
import ai.ibiko.chat.ui.PaymentsActivity;
import ai.ibiko.chat.ui.ProspectorActivity;
import ai.ibiko.chat.ui.ReferralsActivity;
import ai.ibiko.chat.ui.SettingsAutonomyActivity;
import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/**
 * The marketing screens at 200% font size on a small phone, in light and dark: every control can be tapped (48dp, or
 * 36dp for chips), says what it is to a screen reader, and stays on the screen.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w360dp-h740dp-xhdpi")
public class MarketingA11yTest {
    @SuppressWarnings("unchecked")
    private static final Class<? extends Activity>[] SCREENS = new Class[] {HomeActivity.class, InboxActivity.class,
            AdvertiseActivity.class, LocalSearchActivity.class, ReferralsActivity.class, PaymentsActivity.class,
            ExperimentsActivity.class, ProspectorActivity.class, SettingsAutonomyActivity.class};

    @Test
    public void lightAtTwiceTheFontSize() throws Exception {
        check();
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi-night")
    public void darkAtTwiceTheFontSize() throws Exception {
        check();
    }

    private static void check() throws Exception {
        RuntimeEnvironment.setFontScale(2f);
        Context c = RuntimeEnvironment.getApplication();
        seed(c);
        List<String> problems = new ArrayList<String>();
        float dp = c.getResources().getDisplayMetrics().density;
        for (Class<? extends Activity> screen : SCREENS) {
            Activity a = Robolectric.buildActivity(screen, new Intent(c, screen)).create().start().resume().visible().get();
            ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS);
            View root = a.getWindow().getDecorView();
            int width = root.getWidth();
            List<View> all = new ArrayList<View>();
            collect(root, all);
            for (View v : all) {
                String name = screen.getSimpleName() + " " + key(v);
                boolean chip = v.getHeight() < 48 * dp && v.getHeight() >= 36 * dp - 1 && String.valueOf(v.getTag()).contains("chip");
                if (v.getHeight() < 48 * dp - 1 && !chip || v.getWidth() < 36 * dp - 1) {
                    problems.add(name + " is " + Math.round(v.getWidth() / dp) + "x" + Math.round(v.getHeight() / dp) + "dp");
                }
                if (label(v).isEmpty()) {
                    problems.add(name + " has no label");
                }
                int[] at = new int[2];
                v.getLocationInWindow(at);
                if (at[0] < -1 || at[0] + v.getWidth() > width + 1) {
                    problems.add(name + " goes off the screen (" + at[0] + ".." + (at[0] + v.getWidth()) + " of " + width + ")");
                }
            }
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    private static void seed(Context c) throws Exception {
        Brand b = new Brand();
        b.name = "Capital Oracle Projects";
        b.about = "handmade leather sandals and bags";
        b.whatsapp = "08031234567";
        CampaignRunner.brands(c).put(b);
        Product p = new Product();
        p.id = "p1";
        p.name = "Leather sandals with a very long name for wrapping";
        p.price = "15000";
        CampaignRunner.catalog(c).put(p);
        Customer paid = new Customer();
        paid.id = "c1";
        paid.name = "Adaeze Okonkwo-Bello";
        paid.phone = "08031234567";
        paid.email = "ada@example.com";
        paid.optIn = true;
        paid.heard("I have paid", 1);
        paid.bought(15000, 2);
        CustomerStore.of(c).put(paid);
    }

    private static void collect(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) {
            return;
        }
        if (v.hasOnClickListeners() && v.isEnabled() || v instanceof EditText) {
            out.add(v);
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                collect(((ViewGroup) v).getChildAt(i), out);
            }
        }
    }

    private static String label(View v) {
        CharSequence l = v.getContentDescription();
        if ((l == null || l.length() == 0) && v instanceof EditText) {
            l = ((EditText) v).getHint();
        }
        if ((l == null || l.length() == 0) && v instanceof TextView) {
            l = ((TextView) v).getText();
        }
        if ((l == null || l.length() == 0) && v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount() && (l == null || l.length() == 0); i++) {
                l = label(((ViewGroup) v).getChildAt(i));
            }
        }
        return l == null ? "" : l.toString().trim();
    }

    private static String key(View v) {
        String l = label(v).replace('\n', ' ');
        return "\"" + (l.length() > 40 ? l.substring(0, 40) + "…" : l) + "\" (" + v.getClass().getSimpleName() + ", tag "
                + v.getTag() + ")";
    }
}
