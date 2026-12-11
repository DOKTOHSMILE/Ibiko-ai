package ai.ibiko.mesh;

/**
 * Ibiko v1's door to the web ({@link ai.ibiko.ibiko1.Plug.Web}) that goes through a connected Ibiko when this phone
 * is offline: a search or an https page is fetched by the peer and comes back as text. The peer sees what was searched,
 * which is why only connected Ibikos are used.
 */
public final class MeshWeb implements ai.ibiko.ibiko1.Plug.Web {
    static final long WAIT_MS = 60_000;

    private final ai.ibiko.ibiko1.Plug.Web own;
    private final java.util.function.BooleanSupplier online;

    public MeshWeb(ai.ibiko.ibiko1.Plug.Web own, java.util.function.BooleanSupplier online) {
        this.own = own;
        this.online = online;
    }

    @Override
    public String get(String url) {
        if (online.getAsBoolean() || MeshTunnel.active()) {
            return own.get(url);
        }
        Mesh m = MeshService.current();
        return m == null ? null : m.throughPeer("get", url, WAIT_MS);
    }

    @Override
    public String search(String question) {
        if (online.getAsBoolean() || MeshTunnel.active()) {
            return own.search(question);
        }
        Mesh m = MeshService.current();
        return m == null ? null : m.throughPeer("search", question, WAIT_MS);
    }
}
