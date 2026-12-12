package ai.ibiko.ops.ssh;

import java.util.List;

public final class SshConnectionManager {
    public enum State {
        DISCONNECTED, CONNECTING, CONNECTED, AUTHENTICATION_REQUIRED, HOST_VERIFICATION_REQUIRED,
        CONNECTION_FAILED, RECONNECTING, SESSION_CLOSED
    }

    public static final class Link {
        public State state = State.DISCONNECTED;
        public String detail = "";
        public String fingerprint = "";
        public String host = "";
    }

    private final SshTransport transport;
    private final SshHostKeyVerifier keys;
    private final Link link = new Link();

    public SshConnectionManager(SshTransport transport, SshHostKeyVerifier keys) {
        this.transport = transport;
        this.keys = keys;
    }

    public Link link() {
        return link;
    }

    public Link connect(String host, int port, SshTransport.Auth auth, boolean acceptFirstKey, long nowIgnored) {
        link.host = host;
        link.state = State.CONNECTING;
        if (transport == null) {
            link.state = State.CONNECTION_FAILED;
            link.detail = "No SSH transport is configured. I have not opened a connection.";
            return link;
        }
        // the key is judged before the password goes: an unknown or changed server never receives it
        SshTransport.Open open = transport.connect(host, port, auth, 4000, key -> {
            SshHostKeyVerifier.Verdict v = keys.check(host, port, key);
            return v.status == SshHostKeyVerifier.Status.TRUSTED
                    || v.status == SshHostKeyVerifier.Status.FIRST_SEEN && acceptFirstKey;
        });
        link.fingerprint = open.hostKeyFingerprint;
        if (open.networkDown) {
            link.state = State.CONNECTION_FAILED;
            link.detail = "The network failed before a session was established.";
            return link;
        }
        SshHostKeyVerifier.Verdict verdict = keys.check(host, port, open.hostKeyFingerprint);
        if (verdict.status == SshHostKeyVerifier.Status.CHANGED || verdict.status == SshHostKeyVerifier.Status.MISSING) {
            link.state = State.CONNECTION_FAILED;
            link.detail = verdict.status == SshHostKeyVerifier.Status.CHANGED
                    ? "The server's host key changed. I did not continue. Fingerprint " + open.hostKeyFingerprint + "."
                    : "The server didn't present a host key. I did not continue.";
            return link;
        }
        if (verdict.status == SshHostKeyVerifier.Status.FIRST_SEEN) {
            if (!acceptFirstKey) {
                link.state = State.HOST_VERIFICATION_REQUIRED;
                link.detail = "First connection. The host key fingerprint is " + open.hostKeyFingerprint + ". Say you trust it if you recognise it.";
                return link;
            }
            keys.trust(host, port, open.hostKeyFingerprint);
        }
        // the host key is judged first: a changed or unknown server is reported as that, never as a password problem
        if (open.authFailed) {
            link.state = State.AUTHENTICATION_REQUIRED;
            link.detail = "The server rejected those credentials.";
            return link;
        }
        if (!open.ok) {
            link.state = State.CONNECTION_FAILED;
            link.detail = open.error.isEmpty() ? "The connection failed." : open.error;
            return link;
        }
        link.state = State.CONNECTED;
        link.detail = "Connected.";
        return link;
    }

    public SshTransport.Exec exec(List<String> argv, boolean confirmedDestructive) {
        if (link.state != State.CONNECTED) {
            return new SshTransport.Exec(1, "", "not connected", false);
        }
        if (argv == null) {
            return new SshTransport.Exec(1, "", "no command", false);
        }
        if (!confirmedDestructive && destructive(argv)) {
            return new SshTransport.Exec(1, "", "This command can delete or change things on the server. Confirm it first.", false);
        }
        return transport.exec(argv, 4000);
    }

    /** Commands that remove, overwrite, stop or reformat: they run only once the person has confirmed them. */
    static boolean destructive(List<String> argv) {
        String all = (" " + String.join(" ", argv) + " ").toLowerCase(java.util.Locale.US);
        return all.matches("(?s).*[\\s;&|(](rm|rmdir|shred|dd|mkfs(\\.\\w+)?|fdisk|parted|wipefs|truncate|shutdown|reboot|halt|poweroff"
                + "|kill|killall|pkill|userdel|deluser|chmod|chown|crontab|iptables|ufw)\\s.*")
                || all.matches("(?s).*\\b(drop\\s+(table|database)|delete\\s+from|systemctl\\s+(stop|disable|mask)|git\\s+(reset\\s+--hard|clean|push\\s+.*--force))\\b.*")
                || all.matches("(?s).*(^|[^>])>\\s*/(etc|boot|dev|usr|var|bin|sbin)/.*");
    }

    public void markClosed() {
        link.state = State.SESSION_CLOSED;
    }
}
