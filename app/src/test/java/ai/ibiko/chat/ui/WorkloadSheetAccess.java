package ai.ibiko.chat.ui;

/** Reaches WorkloadSheet's package-private note from other packages' tests. */
public final class WorkloadSheetAccess {
    private WorkloadSheetAccess() {
    }

    public static String stale(ai.ibiko.llm.UsageLog.Call c, String brainNow, long now) {
        return WorkloadSheet.staleNote(c, brainNow, now);
    }
}
