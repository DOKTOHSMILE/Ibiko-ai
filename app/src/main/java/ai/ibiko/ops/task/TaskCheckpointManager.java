package ai.ibiko.ops.task;

/** Saves the last verified point a task can resume from. Does not claim a dead process survived. */
public final class TaskCheckpointManager {
    private final TaskStateRepository repository;

    public TaskCheckpointManager(TaskStateRepository repository) {
        this.repository = repository;
    }

    /** False when the checkpoint couldn't be written: the task says so instead of claiming it can resume from it. */
    public boolean save(TaskRecord task, String checkpoint, long now) {
        if (task == null) {
            return false;
        }
        task.checkpoint = checkpoint == null ? "" : checkpoint;
        task.updatedAt = now;
        boolean kept = repository.save(task);
        if (!kept) {
            task.facts.put("checkpoint_unsaved", task.checkpoint); // a restart would begin from an earlier step
        } else {
            task.facts.remove("checkpoint_unsaved");
        }
        return kept;
    }
}
