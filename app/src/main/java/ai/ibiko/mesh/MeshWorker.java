package ai.ibiko.mesh;

/**
 * A worker on another Ibiko ({@link ai.ibiko.agent.Squad.Worker}): the part goes to a connected Ibiko's own model and
 * its report comes back. It writes and reasons only: nothing runs on the other phone (no shell, no files), so the other
 * pilot's phone is never changed by this one.
 */
public final class MeshWorker implements ai.ibiko.agent.Squad.Worker {
    static final long WAIT_MS = 10 * 60_000;
    static final String SYSTEM = "You are a worker on a team, running on another person's phone. Do the part you are"
            + " given as fully as you can in writing: reasoning, a plan, a draft, a review or an answer. You can't run"
            + " commands or open files. End with a short report of what you did and what is left.";

    private final String peerId, name;

    public MeshWorker(String peerId, String name) {
        this.peerId = peerId;
        this.name = name;
    }

    public String name() {
        return name;
    }

    @Override
    public String work(int number, String part) {
        Mesh m = MeshService.current();
        String got = m == null ? null : m.think(peerId, SYSTEM, part, WAIT_MS);
        return got == null ? "(" + name + " didn't answer: the part wasn't done.)" : got;
    }
}
