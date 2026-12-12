package ai.ibiko.ops.ssh;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class SshGuardTest {
    @Test
    public void destructiveCommandsNeedConfirming() {
        assertTrue(SshConnectionManager.destructive(Arrays.asList("rm", "-rf", "/var/www")));
        assertTrue(SshConnectionManager.destructive(Arrays.asList("sh", "-c", "cd /tmp && rm old.log")));
        assertTrue(SshConnectionManager.destructive(Arrays.asList("systemctl", "stop", "nginx")));
        assertTrue(SshConnectionManager.destructive(Arrays.asList("mysql", "-e", "DROP TABLE users")));
        assertFalse(SshConnectionManager.destructive(Arrays.asList("ls", "-la")));
        assertFalse(SshConnectionManager.destructive(Arrays.asList("systemctl", "status", "nginx")));
        assertFalse(SshConnectionManager.destructive(Arrays.asList("df", "-h")));
    }

    @Test
    public void anUnknownServerNeverGetsThePassword() {
        final boolean[] sent = {false};
        SshTransport careful = new SshTransport() {
            @Override
            public Open connect(String host, int port, Auth auth, long timeoutMs) {
                sent[0] = true;
                return new Open(true, "SHA256:abc", "", false, false);
            }

            @Override
            public Open connect(String host, int port, Auth auth, long timeoutMs, java.util.function.Predicate<String> keyOk) {
                if (!keyOk.test("SHA256:abc")) {
                    return new Open(false, "SHA256:abc", "host key not trusted", false, false);
                }
                return connect(host, port, auth, timeoutMs);
            }

            @Override
            public Exec exec(java.util.List<String> argv, long timeoutMs) {
                return new Exec(0, "", "", false);
            }

            @Override
            public java.util.List<RemoteFile> list(String directory) {
                return java.util.Collections.emptyList();
            }

            @Override
            public byte[] download(String path) {
                return new byte[0];
            }

            @Override
            public String upload(String path, byte[] bytes, boolean overwrite) {
                return "";
            }
        };
        SshConnectionManager m = new SshConnectionManager(careful, new SshHostKeyVerifier());
        m.connect("example.org", 22, new SshTransport.Auth("me", "pw".toCharArray(), false), false, 0);
        assertFalse(sent[0]);
        assertTrue(m.link().state == SshConnectionManager.State.HOST_VERIFICATION_REQUIRED);
        m.connect("example.org", 22, new SshTransport.Auth("me", "pw".toCharArray(), false), true, 0);
        assertTrue(sent[0]);
    }
}
