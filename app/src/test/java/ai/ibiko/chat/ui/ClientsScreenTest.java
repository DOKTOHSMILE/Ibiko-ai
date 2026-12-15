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
        ai.ibiko.social.campaign.Product shoe = new ai.ibiko.social.campaign.Product();
        shoe.id = "p1";
        shoe.name = "Block heels";
        CampaignRunner.catalog(c).put(shoe);
        CampaignRunner.brands(c).use(mine.id);
        assertEquals("the owner's workspace doesn't see the client's customer", 0, CustomerStore.of(c).all().size());
        assertEquals("nor the client's products", 0, CampaignRunner.catalog(c).all().size());

        // a client's campaign finds its products and keeps its leads in the client's workspace, whatever is in use
        ai.ibiko.social.campaign.Campaign hers = new ai.ibiko.social.campaign.Campaign();
        hers.id = "c1";
        hers.brief.brandId = ada.id;
        assertEquals(1, CampaignRunner.catalog(c, hers).all().size());
        ai.ibiko.social.campaign.Lead lead = new ai.ibiko.social.campaign.Lead();
        lead.id = "l1";
        lead.campaign = "c1";
        lead.url = "https://example.com/post/1";
        ai.ibiko.social.campaign.LeadSender.store(c, hers).put(lead);
        assertEquals(0, ai.ibiko.social.campaign.LeadSender.store(c).all().size());
        assertEquals(1, ai.ibiko.social.campaign.LeadSender.store(c, hers).all().size());
        assertEquals("reminders look in every workspace", 2, ai.ibiko.marketing.Workspace.every(c, "campaigns/leads.json").size());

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
