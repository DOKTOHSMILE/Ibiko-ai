package ai.ibiko.social.campaign;

import android.content.Context;
import android.content.Intent;
import androidx.annotation.NonNull;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.util.concurrent.TimeUnit;

/**
 * A backstop for the posting alarm: every 15 minutes (as often as Android allows) WorkManager wakes Ibiko, and if a
 * running campaign has a post that is due, the campaign run is started. Some phones drop exact alarms when the app is
 * swiped away or a battery saver runs; WorkManager's jobs survive more of that, though a force-stop still stops both.
 */
public final class PostWorker extends Worker {
    static final String NAME = "ibiko-post-backstop";

    public PostWorker(@NonNull Context c, @NonNull WorkerParameters p) {
        super(c, p);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context c = getApplicationContext();
        try {
            long now = System.currentTimeMillis();
            boolean due = false;
            for (Campaign camp : CampaignRunner.store(c).all()) {
                if (camp.status != Campaign.Status.ACTIVE) {
                    continue;
                }
                for (Campaign.Item it : camp.planned()) {
                    due |= it.at <= now;
                    break;
                }
            }
            if (due && !CampaignRunner.RUNNING.get()) {
                c.sendBroadcast(new Intent(c, CampaignRunner.class).setAction(CampaignRunner.DUE));
            }
        } catch (RuntimeException ignored) {
            // the alarm still runs; the next backstop looks again
        }
        try {
            ai.ibiko.main.DataMeter.sample(c); // the day's data use, read every 15 minutes
        } catch (RuntimeException ignored) {
            // read again next time
        }
        try {
            KeyWatch.daily(c); // a week's warning before the Page key runs out
        } catch (RuntimeException ignored) {
            // asked again tomorrow
        }
        return Result.success();
    }

    /** Keeps the backstop scheduled (once; later calls leave it as it is). */
    public static void keep(Context c) {
        try {
            WorkManager.getInstance(c.getApplicationContext()).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP,
                    new PeriodicWorkRequest.Builder(PostWorker.class, 15, TimeUnit.MINUTES).build());
        } catch (RuntimeException ignored) {
            // WorkManager not ready (a test, an odd phone): the alarm alone carries the posts
        }
    }
}
