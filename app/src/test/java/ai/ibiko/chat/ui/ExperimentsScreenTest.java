package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.List;

import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.marketing.Experiment;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/** Experiments start from a product, show 3 versions with codes, and count the customers each code brought. */
@RunWith(RobolectricTestRunner.class)
public class ExperimentsScreenTest {
    private static String texts(View v) {
        StringBuilder s = new StringBuilder();
        if (v instanceof TextView) {
            s.append(((TextView) v).getText()).append('\n');
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                s.append(texts(((ViewGroup) v).getChildAt(i)));
            }
        }
        return s.toString();
    }

    @Test
    public void startsAnExperimentAndCountsItsCustomers() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Product p = new Product();
        p.id = "p1";
        p.name = "Leather sandals";
        p.price = "15000";
        CampaignRunner.catalog(c).put(p);

        ExperimentsActivity a = Robolectric.buildActivity(ExperimentsActivity.class,
                new Intent(c, ExperimentsActivity.class).putExtra(ExperimentsActivity.EXTRA_PRODUCT, "p1"))
                .create().start().resume().visible().get();
        List<Experiment> all = Experiment.load(Experiment.file(c));
        assertEquals(1, all.size());
        String code = all.get(0).versions.get(0).code;
        String shown = texts(a.getWindow().getDecorView());
        assertTrue(shown, shown.contains("Not enough data yet: 0 enquiries"));
        assertTrue(shown, shown.contains("Price-led · ref " + code + " · 0 enquiries"));
        assertNotNull(a.getWindow().getDecorView().findViewWithTag("experiment_start_p1"));

        Customer ada = new Customer();
        ada.id = "a";
        ada.heard("Hello, I'm interested in the Leather sandals (ref " + code + ")", System.currentTimeMillis());
        CustomerStore.of(c).put(ada);
        a.draw();
        shown = texts(a.getWindow().getDecorView());
        assertTrue(shown, shown.contains("Price-led · ref " + code + " · 1 enquiries"));
    }
}
