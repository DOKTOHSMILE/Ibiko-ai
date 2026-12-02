package ai.ibiko.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

/** An API host the phone's DNS can't find ("Unable to resolve host brewkeg.dev") is found over DNS-over-HTTPS. */
public class DnsRescueTest {
    @Test
    public void readsTheAddressesOfADnsJsonAnswer() {
        String cloudflare = "{\"Status\":0,\"Question\":[{\"name\":\"brewkeg.dev\",\"type\":1}],\"Answer\":[{\"name\":\"brewkeg.dev\","
                + "\"type\":1,\"TTL\":300,\"data\":\"194.163.143.87\"}]}";
        assertEquals(Arrays.asList("194.163.143.87"), DnsRescue.addresses(cloudflare));
        String withCname = "{\"Answer\":[{\"name\":\"a.example\",\"type\":5,\"data\":\"b.example.\"},{\"name\":\"b.example\",\"type\":1,"
                + "\"data\":\"10.0.0.7\"}]}";
        assertEquals(Arrays.asList("10.0.0.7"), DnsRescue.addresses(withCname));
        assertTrue(DnsRescue.addresses("{\"Status\":3}").isEmpty());
    }

    /** Live (IBIKO_LIVE_DNS=1): brewkeg.dev found over DNS-over-HTTPS. */
    @Test
    public void findsARealHost() {
        org.junit.Assume.assumeTrue("1".equals(System.getenv("IBIKO_LIVE_DNS")));
        java.net.InetAddress a = DnsRescue.lookup("brewkeg.dev");
        assertNotNull(a);
        System.out.println("DNS: brewkeg.dev -> " + a.getHostAddress());
    }
}
