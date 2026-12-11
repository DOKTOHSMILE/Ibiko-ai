package ai.ibiko.ops.pipe;

import java.util.Locale;

import ai.ibiko.ops.mind.ClaimCheck;
import ai.ibiko.ops.recon.EditableScene;

/**
 * One typed reading for text and for voice. It does not run tools and it is
 * not a second brain. Ibiko is a role for coding talk, under this same reading.
 */
public final class BrainCoordinator {
    public enum Kind { ANSWER, CLARIFY, RESEARCH, EXECUTE_ACTION, DEBATE, UNSUPPORTED }

    public static final class Decision {
        public final Kind kind;
        /** "talk", "create", or "ibiko" when one should speak. Empty when the user named nobody and the words are not a coding task. */
        public final String mode;
        public final StructuredActionPlan plan;

        Decision(Kind kind, String mode, StructuredActionPlan plan) {
            this.kind = kind;
            this.mode = mode == null ? "" : mode;
            this.plan = plan;
        }
    }

    public Decision decide(String text, EditableScene scene) {
        StructuredActionPlan plan = new RequestGateway().accept(text, scene);
        String raw = text == null ? "" : text.trim();
        if (raw.isEmpty() || plan.operation == StructuredActionPlan.Operation.REJECT) {
            return new Decision(Kind.UNSUPPORTED, "", plan);
        }
        ModeAddress.Address who = new ModeAddress().read(raw);
        if (who.unknown != null) {
            return new Decision(Kind.CLARIFY, "", plan);
        }
        String mode = who.mode == null ? "" : who.mode;
        String n = raw.toLowerCase(Locale.US);
        if (mode.isEmpty()) {
            mode = role(n);
        }
        if (n.contains("debate")) {
            return new Decision(Kind.DEBATE, mode, plan);
        }
        if (ClaimCheck.wanted(raw)) {
            return new Decision(Kind.RESEARCH, mode, plan);
        }
        switch (plan.operation) {
            case DETACH:
            case DELETE:
            case RECONSTRUCT:
            case PICK:
            case LEARN:
            case STORAGE:
                return new Decision(Kind.EXECUTE_ACTION, mode, plan);
            case CLOCK:
            case MODEL:
            case ABILITIES:
            case ANSWER:
            case EXPLAIN:
            case CHAT:
            case RESEARCH:
                return new Decision(plan.operation == StructuredActionPlan.Operation.RESEARCH ? Kind.RESEARCH : Kind.ANSWER, mode, plan);
            default:
                return new Decision(Kind.ANSWER, mode, plan);
        }
    }

    static boolean coding(String n) {
        return n.matches(".*(fix (this|the|a) bug|stack trace|compile|gradle|termux|write a (function|class|script)|debug this|source code|git commit|git status).*")
                || n.matches(".*\\bssh\\b.*");
    }

    /** Empty when the words do not pick a role. Naming someone still wins. */
    static String role(String n) {
        if (n.matches(".*(what could go wrong|is this safe|is it safe|is ssh safe|the risks?|should i trust|what are the dangers|what if this fails).*")) {
            return "talk";
        }
        if (n.matches(".*(how will (people|they|he|she) feel|talk me through|comfort me|encourage me|i'm worried|i am worried).*")) {
            return "create";
        }
        if (n.matches("^(do not|don't|dont|never|stop)\\b.*") || n.matches(".*(do not|don't|dont|never) (ssh|compile|debug|commit).*")) {
            return "";
        }
        if (coding(n)) {
            return "ibiko";
        }
        return "";
    }
}
