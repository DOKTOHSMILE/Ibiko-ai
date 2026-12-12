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
}
