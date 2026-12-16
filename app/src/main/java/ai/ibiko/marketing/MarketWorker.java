package ai.ibiko.marketing;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Every 6 hours, when the phone is online, looks up the deals still being sourced on Jiji, Jumia and Konga and adds
 * the cheapest matching listings (see {@link MarketWatch}). "Check now" on a deal runs it at once for that deal.
 */
public final class MarketWorker extends Worker {
    static final String NAME = "ibiko-market-watch";
    static final String NOW = "ibiko-market-watch-now";
    static final String CHANNEL = "ibiko_deals";
    static final String DEAL = "deal";
    /** How long one search page gets, a "Just a moment" check included. */
    static final long PAGE_MS = 35_000L;

    public MarketWorker(@NonNull Context c, @NonNull WorkerParameters p) {
        super(c, p);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context c = getApplicationContext();
        String only = getInputData().getString(DEAL);
        try {
            DealStore store = DealStore.of(c);
            List<Deal> due;
            if (only != null) {
                Deal d = store.get(only);
                due = new java.util.ArrayList<Deal>();
                if (d != null) {
                    due.add(d);
                }
            } else {
                due = MarketWatch.due(store.all(), System.currentTimeMillis());
            }
            for (Deal d : due) {
                if (isStopped()) {
                    break;
                }
                check(c, store, d);
            }
        } catch (RuntimeException | java.io.IOException ignored) {
            // looked at again in 6 hours
        }
        return Result.success();
    }

    /** One deal on every watched site; saves it and tells the owner when something cheaper turned up. */
    static void check(Context c, DealStore store, Deal d) throws java.io.IOException {
        long before = MarketWatch.best(d);
        long start = System.currentTimeMillis();
        for (String site : MarketWatch.SITES) {
            String page = PageReader.read(c, PriceSites.search(site, d.product), MarketWatch.LISTINGS, PAGE_MS);
            if (page != null) {
                MarketWatch.merge(d, site, MarketWatch.listings(page, site), System.currentTimeMillis());
            }
        }
        Deal now = store.get(d.id); // the owner may have changed it while the pages loaded: keep their copy
        if (now == null) {
            return; // removed meanwhile
        }
        int added = 0;
        for (Deal.Offer o : d.offers) {
            if (o.found && o.at >= start && !now.dismissed.contains(o.url) && !hasUrl(now, o.url)
                    && now.offers.size() < MarketWatch.MOST_OFFERS) {
                now.offers.add(o);
                added++;
            }
        }
        now.watched = System.currentTimeMillis();
        store.put(now);
        String news = MarketWatch.news(now, before, added);
        if (news != null) {
            tell(c, now, news);
        }
    }

    private static boolean hasUrl(Deal d, String url) {
        for (Deal.Offer o : d.offers) {
            if (o.url.equals(url)) {
                return true;
            }
        }
        return false;
    }

    private static void tell(Context c, Deal d, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Deals", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Cheaper listings Ibiko finds for your deals");
            nm.createNotificationChannel(ch);
        }
        int id = 7400 + (d.id.hashCode() & 0xff);
        PendingIntent open = PendingIntent.getActivity(c, id,
                ai.ibiko.chat.ui.DealsActivity.open(c, d.id).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(ai.ibiko.R.drawable.ic_send)
                .setContentTitle(d.product)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        try {
            ai.ibiko.main.Notices.log(c, id, n);
            nm.notify(id, n);
        } catch (SecurityException noPermission) {
            // notifications off: the deal shows the listings when opened
        }
    }

    /** Online; on Wi-Fi only (an unmetered network) while Data saver is on. */
    private static Constraints online(Context c) {
        return new Constraints.Builder().setRequiredNetworkType(ai.ibiko.main.DataMeter.saver(c)
                ? NetworkType.UNMETERED : NetworkType.CONNECTED).build();
    }

    /** Keeps the 6-hourly check scheduled (once; later calls leave it as it is). */
    public static void keep(Context c) {
        schedule(c, ExistingPeriodicWorkPolicy.KEEP);
    }

    /** Schedules it again with the network it now needs (after Data saver is switched). */
    public static void reschedule(Context c) {
        schedule(c, ExistingPeriodicWorkPolicy.UPDATE);
    }

    private static void schedule(Context c, ExistingPeriodicWorkPolicy policy) {
        try {
            WorkManager.getInstance(c.getApplicationContext()).enqueueUniquePeriodicWork(NAME, policy,
                    new PeriodicWorkRequest.Builder(MarketWorker.class, 6, TimeUnit.HOURS).setConstraints(online(c)).build());
        } catch (RuntimeException ignored) {
            // WorkManager not ready (a test, an odd phone): "Check now" still works from the deal
        }
    }

    /** Looks one deal up now, in the background. False when it couldn't be started. */
    public static boolean now(Context c, String dealId) {
        try {
            WorkManager.getInstance(c.getApplicationContext()).enqueueUniqueWork(NOW + "-" + dealId, ExistingWorkPolicy.KEEP,
                    new OneTimeWorkRequest.Builder(MarketWorker.class).setConstraints(online(c))
                            .setInputData(new androidx.work.Data.Builder().putString(DEAL, dealId).build()).build());
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
