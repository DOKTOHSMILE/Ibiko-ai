package ai.ibiko.turn;

import java.util.List;

/** Either a switch to Ibiko, or what Ibiko says. */
public final class TurnRoute {
    public final boolean switchOnly;
    public final List<TurnLine> lines;

    public TurnRoute(boolean switchOnly, List<TurnLine> lines) {
        this.switchOnly = switchOnly;
        this.lines = lines;
    }
}
