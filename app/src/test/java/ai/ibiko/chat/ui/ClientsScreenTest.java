package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;

/** Client workspaces: a client's customers stay in its workspace, and its monthly report is ready to send. */
@RunWith(RobolectricTestRunner.class)
public class ClientsScreenTest {
    @Test
    public void aClientsCustomersStayApartAndItsReportSends() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Brand mine = new Brand();
        mine.name = "Bola Phones";
        CampaignRunner.brands(c).put(mine);
        Brand ada = new Brand();
        ada.name = "Ada Shoes";
        ada.client = true;
        ada.fee = 30000;
        CampaignRunner.brands(c).put(ada);

        CampaignRunner.brands(c).use(ada.id);
        Customer buyer = new Customer();
        buyer.name = "Ngozi";
        buyer.at = System.currentTimeMillis();
        CustomerStore.of(c).put(buyer);
        assertEquals(1, CustomerStore.of(c).all().size());
        CampaignRunner.brands(c).use(mine.id);
        assertEquals("the owner's workspace doesn't see the client's customer", 0, CustomerStore.of(c).all().size());

        ClientsActivity a = Robolectric.buildActivity(ClientsActivity.class).create().start().resume().visible().get();
        View page = a.getWindow().getDecorView();
        page.findViewWithTag("clients_pick_" + ada.id).performClick();
        TextView report = page.findViewWithTag("clients_report");
        assertNotNull(report);
        String text = report.getText().toString();
        assertTrue(text, text.startsWith("Ada Shoes: monthly report, "));
        assertTrue(text, text.contains("New customers: 1"));
        page.findViewWithTag("clients_send").performClick();
        Intent sent = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(text, ((Intent) sent.getParcelableExtra(Intent.EXTRA_INTENT)).getStringExtra(Intent.EXTRA_TEXT));
    }
}
