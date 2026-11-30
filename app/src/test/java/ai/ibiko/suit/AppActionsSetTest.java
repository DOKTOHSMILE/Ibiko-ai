package ai.ibiko.suit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The app-actions training set (tools/build_app_actions_set.py) checked with the app's own parser: every reply that should
 * operate the app carries exactly the expected function code, with its arguments, and every reply that should only talk
 * carries none. Runs when IBIKO_ACTIONS_SET=out.jsonl and IBIKO_ACTIONS_EXPECTED=expected.txt are set.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class AppActionsSetTest {
    @Test
    public void everyReplyParsesToTheExpectedCode() throws Exception {
        String set = System.getenv("IBIKO_ACTIONS_SET"), expected = System.getenv("IBIKO_ACTIONS_EXPECTED");
        org.junit.Assume.assumeTrue(set != null && expected != null);
        List<String> chats = Files.readAllLines(Paths.get(set), StandardCharsets.UTF_8);
        List<String> codes = Files.readAllLines(Paths.get(expected), StandardCharsets.UTF_8);
        assertEquals(chats.size(), codes.size());
        int checked = 0;
        for (int i = 0; i < chats.size(); i++) {
            JSONArray msgs = new JSONObject(chats.get(i)).getJSONArray("messages");
            String reply = msgs.getJSONObject(msgs.length() - 1).getString("content");
            FunctionCode.Call call = FunctionCode.parse(reply);
            String want = codes.get(i).trim();
            if (want.equals("-")) {
                assertNull("line " + (i + 1) + ": no code expected in " + reply, call);
            } else {
                assertNotNull("line " + (i + 1) + ": " + want + " expected in " + reply, call);
                assertEquals("line " + (i + 1) + ": " + reply, want, call.code.name());
                assertTrue("line " + (i + 1) + ": arguments missing in " + reply, !call.code.needsArgs() || !call.args.isEmpty());
                // the sentence after the code never claims the function already ran
                String said = FunctionCode.withoutCode(reply).toLowerCase(java.util.Locale.ROOT);
                assertTrue("line " + (i + 1) + ": claims it ran: " + said, !said.matches(".*\\b(i (have|'ve) (posted|searched|sent|run|ran|made|created|saved)|done:|it's done)\\b.*"));
            }
            checked++;
        }
        System.out.println("APP ACTIONS: " + checked + " replies checked with FunctionCode.parse");
    }
}
