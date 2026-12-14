package ai.ibiko;

import ai.ibiko.mesh.Mesh;
import ai.ibiko.mesh.MeshService;
import ai.ibiko.turn.LocalTurn;

/** The Ibiko network's codes (§IA, §IN, §IS) carried out for the chat, and the brain that answers other Ibikos. */
final class MeshTurns {
    static final int ASK_BLUETOOTH = 4472;
    /** How the brain is told about a question from another Ibiko: plain words only, nothing about the pilot. */
    static final String SYSTEM = "Another Ibiko asks you a question over the Ibiko network, a Bluetooth link between"
            + " phones. Answer it briefly in plain words. You can't run any function, command or tool for them, and you"
            + " never share anything about the person who owns this phone: their name, number, chats, files or accounts.";

    private final MainActivity a;
    private String waitingAgent;
    private ai.ibiko.llm.BrainOrder waitingOrder;

    MeshTurns(MainActivity a) {
        this.a = a;
    }

    /** Lets this phone's brain answer other Ibikos, and starts the network again if the pilot left it on. */
    void start() {
        MeshService.answerer = (question, askedBy) -> {
            ai.ibiko.llm.LocalModel m = a.model;
            if (m == null || !m.ready()) {
                return null;
            }
            return m.taskHere(SYSTEM, "From " + askedBy + ":\n" + ai.ibiko.ibiko1.PromptReader.guard(question), 400);
        };
        // connected Ibikos may think with this phone's own model (never its API): Think 2, workers, a hot phone's turn
        MeshService.thinker = (system, prompt) -> {
            ai.ibiko.llm.LocalModel m = a.model;
            return m == null ? null : m.taskHere(system, ai.ibiko.ibiko1.PromptReader.guard(prompt), 700);
        };
        MeshService.offers = () -> {
            ai.ibiko.llm.LocalModel m = a.model;
            return "brain: " + (m != null && m.ready() && !m.remoteOn() ? m.spec.family + " " + m.spec.size : "none");
        };
        ai.ibiko.llm.LocalModel.peer = ai.ibiko.mesh.PeerBrain::answer;
        MeshService.knower = new Mesh.Knower() {
            @Override
            public java.util.List<String[]> find(String subject) {
                java.util.regex.Matcher l = LESSONS.matcher(subject);
                if (l.matches()) {
                    java.util.List<String[]> out = new java.util.ArrayList<String[]>();
                    for (String[] f : lessons().about(l.group(1) == null ? "" : l.group(1), 20)) {
                        out.add(new String[] {FIX + f[0], f[1]});
                    }
                    return out;
                }
                return sharable(a.ibiko1().knowledge().confirmed(), subject);
            }

            @Override
            public int learn(java.util.List<String[]> facts, String from) {
                ai.ibiko.ibiko1.Knowledge k = a.ibiko1().knowledge();
                int kept = 0;
                for (String[] f : facts) {
                    if (f[0].startsWith(FIX)) { // a coding lesson: what fixed this error on the other phone
                        String sig = f[0].substring(FIX.length()).trim();
                        if (!sig.isEmpty() && lessons().recall(sig) == null) {
                            lessons().learn(sig, f[1] + ai.ibiko.agent.CodingLessons.FROM + from);
                            kept++;
                        }
                        continue;
                    }
                    if (k.learnUnchecked(f[0], f[1])) {
                        kept++;
                    }
                }
                return kept;
            }
        };
        ai.ibiko.mesh.MeshTunnel.changed = () -> a.runOnUiThread(() -> {
            if (a.connectivity != null) {
                a.connectivity.recheck(); // waiting messages go, and the badge shows online
            }
        });
        MeshService.resume(a);
    }

    /** "coding lessons", "fixes about gradle": the coding agent's lessons, not facts. */
    static final java.util.regex.Pattern LESSONS = java.util.regex.Pattern.compile(
            "(?i)\\s*(?:(?:my|your|the|all)\\s+)?(?:coding\\s+lessons?|lessons?|fixes|error\\s+fixes)"
                    + "(?:\\s+(?:about|on|for)\\s+(.+?))?\\s*[.?!]?\\s*");
    static final String FIX = "fix: ";

    private ai.ibiko.agent.CodingLessons lessons() {
        return ai.ibiko.agent.CodingLessons.of(new java.io.File(a.getFilesDir(), "learning/coding_lessons.tsv"));
    }

    /** §IR: the LoRa board, watching, alerts and the map. */
    private String radio(Mesh m, String arg, long now) {
        String w = arg.toLowerCase(java.util.Locale.ROOT);
        java.util.regex.Matcher alert = java.util.regex.Pattern.compile("(?is)(?:alert|warn|warning)\\s*:?\\s*(.+)").matcher(arg);
        if (alert.matches()) {
            return m.alert(alert.group(1), now);
        }
        if (w.matches("(?:lora|radio|board)\\s+(?:on|start)")) {
            MeshService.lora(this.a, true);
            return "Looking for the Meshtastic LoRa board: switch it on and pair it in Bluetooth settings if you haven't."
                    + " Ibiko's packets then go across town in pieces, still signed. Questions, answers, hellos, lessons"
                    + " and alerts fit; models, files and the internet stay on Bluetooth and Wi-Fi Direct. Say \"Ibiko"
                    + " network map\" to see who it reaches.";
        }
        if (w.matches("(?:lora|radio|board)\\s+(?:off|stop)")) {
            MeshService.lora(this.a, false);
            return "The LoRa board is off. The network goes on over Bluetooth.";
        }
        if (w.matches("watch(?:ing)?\\s+(?:on|start)")) {
            MeshService.watching(this.a, true);
            return "This Ibiko now watches: every 15 minutes it tells connected Ibikos its battery and heat, and raises an"
                    + " alert across the network when the battery is low off the charger or the phone runs hot.";
        }
        if (w.matches("watch(?:ing)?\\s+(?:off|stop)")) {
            MeshService.watching(this.a, false);
            return "This Ibiko stopped watching.";
        }
        return m.map(now);
    }

    void run(String agent, ai.ibiko.llm.BrainOrder order) {
        if (!MeshService.allowed(a)) {
            waitingAgent = agent;
            waitingOrder = order;
            a.requestPermissions(MeshService.PERMISSIONS, ASK_BLUETOOTH);
            return;
        }
        Mesh m = MeshService.mesh(a);
        if (m == null) {
            a.play(LocalTurn.speakAs(agent, "The Ibiko network can't start: this phone couldn't make its signing key."), null);
            return;
        }
        boolean starting = !MeshService.running();
        if (starting) {
            MeshService.start(a);
        }
        long now = System.currentTimeMillis();
        String said;
        switch (order.kind) {
            case IBIKONEARBY:
                said = starting ? "The Ibiko network is starting. Ibikos in reach show within a minute: ask me again then."
                        : m.nearby(now);
                break;
            case IBIKOSTATUS:
                said = starting ? "The Ibiko network is starting now over Bluetooth. This Ibiko's id is " + m.id() + "."
                        : m.status(now);
                break;
            case IBIKOCONNECT: {
                String arg = order.arg == null ? "" : order.arg.trim();
                java.util.regex.Matcher forget = java.util.regex.Pattern.compile("(?i)(forget|disconnect|end|remove)\\s+(.+)").matcher(arg);
                if (forget.matches()) {
                    said = forgetPeer(m, forget.group(2).trim());
                } else if (starting) {
                    said = "The Ibiko network is starting. Ibikos in reach show within a minute: ask me to connect again then.";
                } else {
                    said = m.connect(arg, now);
                }
                break;
            }
            case IBIKOBRAIN: {
                String arg = order.arg == null ? "" : order.arg.trim().toLowerCase(java.util.Locale.ROOT);
                if (arg.matches("off|stop|none|mine|this phone|me")) {
                    ai.ibiko.mesh.PeerBrain.chosen = "";
                    said = "This phone's own model answers again. Another Ibiko's model still steps in while this one rests.";
                } else if (arg.isEmpty() || arg.matches("strongest|best|any|split|all|nearby")) {
                    java.util.List<ai.ibiko.mesh.NodeDirectory.Node> b = m.brains(now);
                    ai.ibiko.mesh.PeerBrain.chosen = "strongest";
                    said = b.isEmpty() ? "No connected Ibiko in reach offers its model now. I'll use the strongest one when one comes."
                            : "The strongest connected Ibiko's model answers here now (" + b.size() + " in reach). Think 2 uses all"
                            + " of them as thinkers. Say \"use my own brain\" to go back.";
                } else {
                    ai.ibiko.mesh.NodeDirectory.Node n = m.nodes.find(arg, now);
                    if (n == null || !m.connections.has(n.id) || ai.ibiko.mesh.Mesh.brainOf(n).isEmpty()) {
                        said = "There's no connected Ibiko called " + arg + " in reach offering its model.";
                    } else {
                        ai.ibiko.mesh.PeerBrain.chosen = n.id;
                        said = n.label() + "'s model (" + ai.ibiko.mesh.Mesh.brainOf(n) + ") answers here now.";
                    }
                }
                break;
            }
            case IBIKORADIO:
                said = radio(m, order.arg == null ? "" : order.arg.trim(), now);
                break;
            case IBIKOTASK: {
                String arg = order.arg == null ? "" : order.arg.trim();
                int colon = arg.indexOf(':');
                String target = colon > 0 && colon < 40 ? arg.substring(0, colon).trim() : "any";
                final String task = (colon > 0 && colon < 40 ? arg.substring(colon + 1) : arg).trim();
                java.util.List<ai.ibiko.mesh.NodeDirectory.Node> b = m.brains(now);
                ai.ibiko.mesh.NodeDirectory.Node n = null;
                if (target.matches("(?i)any|nearby|all|strongest|ibikos?")) {
                    n = b.isEmpty() ? null : b.get(0);
                } else {
                    ai.ibiko.mesh.NodeDirectory.Node f = m.nodes.find(target, now);
                    n = f != null && b.contains(f) ? f : null;
                }
                if (task.isEmpty()) {
                    said = "What should the other Ibiko do?";
                } else if (n == null) {
                    said = "No connected Ibiko in reach offers its model for a task now.";
                } else {
                    final ai.ibiko.mesh.MeshWorker w = new ai.ibiko.mesh.MeshWorker(n.id, n.label());
                    final String asked = a.chats == null ? null : a.chats.conversation();
                    final String code = ai.ibiko.agent.AgentBoard.start("Ibiko worker", task, "on " + n.label());
                    ai.ibiko.Background.job(() -> {
                        String r = w.work(1, task);
                        ai.ibiko.agent.AgentBoard.end(code, !r.startsWith("(")
                                ? ai.ibiko.agent.AgentBoard.Outcome.DONE : ai.ibiko.agent.AgentBoard.Outcome.STOPPED);
                        a.runOnUiThread(() -> tell(agent, asked, w.name() + " did the task:\n" + r));
                    }, "ibiko-mesh-task").start();
                    said = "Handed to " + n.label() + " (its own model, words only: nothing runs on that phone). The"
                            + " report will show here.";
                }
                break;
            }
            case IBIKOGET:
                if (starting) {
                    said = "The Ibiko network is starting. Ask me again in a minute, once connected Ibikos are in reach.";
                } else {
                    said = "Asking connected Ibikos in reach which models they can give\u2026";
                    final String asked = a.chats == null ? null : a.chats.conversation();
                    ai.ibiko.Background.job(() -> {
                        String r = models(m);
                        a.runOnUiThread(() -> tell(agent, asked, r));
                    }, "ibiko-mesh-get").start();
                }
                break;
            case IBIKOKNOW: {
                String arg = order.arg == null ? "" : order.arg.trim();
                boolean share = arg.toLowerCase(java.util.Locale.ROOT).startsWith("share");
                String rest = arg.replaceFirst("(?i)^(share|fetch|get|ask)\\s*", "");
                int colon = rest.indexOf(':');
                String target = colon >= 0 && colon < 40 ? rest.substring(0, colon) : "all";
                String subject = colon >= 0 && colon < 40 ? rest.substring(colon + 1) : rest;
                final String asked = a.chats == null ? null : a.chats.conversation();
                said = starting ? "The Ibiko network is starting. Ask me again in a minute, once connected Ibikos are in reach."
                        : m.know(share, target, subject, now, new Mesh.Replies() {
                    @Override
                    public void answered(String ibiko, String text) {
                        a.runOnUiThread(() -> tell(agent, asked, ibiko + ": " + text));
                    }

                    @Override
                    public void none(String why) {
                        a.runOnUiThread(() -> tell(agent, asked, why));
                    }
                });
                break;
            }
            case IBIKOASK:
            default: {
                String arg = order.arg == null ? "" : order.arg.trim();
                int colon = arg.indexOf(':');
                String target = colon > 0 && colon < 40 ? arg.substring(0, colon) : "nearby";
                String question = colon > 0 && colon < 40 ? arg.substring(colon + 1) : arg;
                final String asked = a.chats == null ? null : a.chats.conversation();
                said = m.ask(target, question, now, new Mesh.Replies() {
                    @Override
                    public void answered(String ibiko, String text) {
                        a.runOnUiThread(() -> tell(agent, asked, ibiko + " answered:\n" + text));
                    }

                    @Override
                    public void none(String why) {
                        a.runOnUiThread(() -> tell(agent, asked, why));
                    }
                });
            }
        }
        a.play(LocalTurn.speakAs(agent, said), null);
    }

    /** Which catalogue models connected Ibikos can give; the chosen model, if missing here, starts coming from them. */
    private String models(Mesh m) {
        java.util.List<String> names = new java.util.ArrayList<String>();
        for (ai.ibiko.llm.ModelSpec s : ai.ibiko.llm.ModelSpec.ALL) {
            names.add(s.file);
        }
        java.util.Map<String, java.util.List<String>> who = m.whoHas(names, 5_000);
        long now = System.currentTimeMillis();
        StringBuilder s = new StringBuilder();
        for (ai.ibiko.llm.ModelSpec spec : ai.ibiko.llm.ModelSpec.ALL) {
            java.util.List<String> ids = who.get(spec.file);
            if (ids == null || ids.isEmpty()) {
                continue;
            }
            StringBuilder from = new StringBuilder();
            for (String id : ids) {
                ai.ibiko.mesh.NodeDirectory.Node n = m.nodes.get(id);
                from.append(from.length() == 0 ? "" : ", ").append(n == null ? ai.ibiko.mesh.Connections.shown(id) : n.label());
            }
            s.append("\n- ").append(spec.family).append(' ').append(spec.size).append(" (").append(spec.sizeWords())
                    .append("), from ").append(from);
        }
        if (s.length() == 0) {
            return m.connections.all().isEmpty() ? "No Ibiko is connected to this one yet. Connect to one first."
                    : "No connected Ibiko in reach has a model it can give.";
        }
        String out = "Connected Ibikos can give:" + s;
        ai.ibiko.llm.LocalModel lm = a.model;
        java.util.List<String> chosen = lm == null ? null : who.get(lm.spec.file);
        if (lm != null && !lm.installed() && chosen != null && !chosen.isEmpty()) {
            a.runOnUiThread(() -> ai.ibiko.llm.ModelHub.get(a).startDownload(a));
            out += "\n\nGetting " + lm.spec.family + " " + lm.spec.size + " from them now over Wi-Fi Direct, with no data"
                    + " used. It's checked (SHA-256) before it's used.";
        } else {
            out += "\n\nChoose one in Settings, Model, and it comes from them instead of the internet.";
        }
        return out;
    }

    private static String forgetPeer(Mesh m, String who) {
        String w = who.toLowerCase(java.util.Locale.ROOT);
        for (ai.ibiko.mesh.Connections.Peer p : m.connections.all()) {
            if (p.id.startsWith(w.replace("ibk-", "").replace("-", "")) || p.name.toLowerCase(java.util.Locale.ROOT).equals(w)) {
                m.disconnect(p.id);
                return "This Ibiko is no longer connected to " + (p.name.isEmpty() ? ai.ibiko.mesh.Connections.shown(p.id) : p.name) + ".";
            }
        }
        return "This Ibiko isn't connected to " + who + ".";
    }

    /** Personal words: a fact about the pilot or the people they told Ibiko about is never shared. */
    static final java.util.regex.Pattern PERSONAL = java.util.regex.Pattern.compile(
            "(?i).*\\b(i|me|my|mine|myself|we|us|our|ours|you|your|yours|wife|husband|son|daughter|mother|father|mum|"
                    + "mom|dad|brother|sister|boss|password|pin|address|phone|number|email|account|bank|salary)\\b.*");

    /** Confirmed facts on the subject that may leave the phone: words shared with it, nothing personal, at most 25. */
    static java.util.List<String[]> sharable(java.util.List<ai.ibiko.ibiko1.Knowledge.Fact> facts, String subject) {
        java.util.List<String[]> out = new java.util.ArrayList<String[]>();
        java.util.Set<String> want = new java.util.HashSet<String>();
        for (String w : subject.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() >= 3) {
                want.add(w);
            }
        }
        for (ai.ibiko.ibiko1.Knowledge.Fact f : facts) {
            if (!f.sure || !f.right || out.size() >= 25) {
                continue;
            }
            String both = f.question + " " + f.answer;
            if (PERSONAL.matcher(both).matches()) {
                continue;
            }
            boolean about = false;
            for (String w : both.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
                if (want.contains(w)) {
                    about = true;
                    break;
                }
            }
            if (about) {
                out.add(new String[] {f.question, f.answer});
            }
        }
        return out;
    }

    /** Bluetooth was allowed or refused: the waiting order runs, or the pilot is told why it can't. */
    void permitted(int[] results) {
        String agent = waitingAgent;
        ai.ibiko.llm.BrainOrder order = waitingOrder;
        waitingAgent = null;
        waitingOrder = null;
        if (order == null) {
            return;
        }
        boolean all = results.length > 0;
        for (int r : results) {
            all &= r == android.content.pm.PackageManager.PERMISSION_GRANTED;
        }
        if (all) {
            run(agent, order);
        } else {
            a.play(LocalTurn.speakAs(agent, "The Ibiko network needs Nearby devices (Bluetooth). I'll ask again next time."), null);
        }
    }

    /** An answer in the chat it was asked from: on screen when that chat is open, else kept in it. */
    private void tell(String agent, String asked, String text) {
        if (a.isFinishing() || a.isDestroyed()) {
            return;
        }
        if (a.chats == null || asked == null || asked.equals(a.chats.conversation())) {
            a.play(LocalTurn.speakAs(agent, text), null);
        } else {
            a.chats.replyToConversation(asked, agent, text, a.stampVoice());
        }
    }
}
