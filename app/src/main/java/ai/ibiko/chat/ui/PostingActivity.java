package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import ai.ibiko.social.PostWindow;
import ai.ibiko.social.campaign.CampaignRunner;

/**
 * The posting screen: one campaign post put out on screen, the network's own page shown while Ibiko opens its
 * composer, types the words, attaches the picture and presses Post, as the person would. A page on screen runs at full
 * speed, so a composer that never opened in a hidden page opens here; the person watches each step and can close it at
 * any time. It says how it went, and closes itself after a post went out.
 */
public final class PostingActivity extends Activity {
    static final String CAMPAIGN = "campaign", ITEM = "item";

    private FrameLayout frame;
    private TextView status, shareInstead;
    private final TextView[] steps = new TextView[PostWindow.STEPS.length];
    private volatile boolean running, finished;
    /** Posts going out now, by item: a recreated screen (a turn of the phone) must not start the same post again. */
    static final java.util.Set<String> GOING = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    public static Intent intent(Context c, String campaignId, String itemId) {
        return new Intent(c, PostingActivity.class).putExtra(CAMPAIGN, campaignId).putExtra(ITEM, itemId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); // the post finishes before the screen sleeps
        // the frame (title, status, steps, the page, Share / Close) is res/layout/screen_posting.xml
        Screen s = Screen.of(this, ai.ibiko.R.layout.screen_posting);
        LinearLayout root = s.column();
        status = s.text(ai.ibiko.R.id.posting_status, 14, Ui.SUB, false);
        LinearLayout row = s.find(ai.ibiko.R.id.posting_steps);
        for (int i = 0; i < steps.length; i++) {
            steps[i] = Ui.oneLine(Ui.text(this, "", 12, Ui.SUB, true));
            steps[i].setGravity(android.view.Gravity.CENTER);
            steps[i].setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            p.setMargins(i == 0 ? 0 : Ui.dp(this, 4), 0, 0, 0);
            row.addView(steps[i], p);
        }
        showSteps(0);
        frame = s.find(ai.ibiko.R.id.posting_frame);
        shareInstead = s.button(ai.ibiko.R.id.posting_share, true);
        TextView close = s.button(ai.ibiko.R.id.posting_close, false);
        close.setOnClickListener(v -> finish());
        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        PostWindow.attach(frame);
        PostWindow.watch(st -> {
            showSteps(PostWindow.done(st));
            String line = PostWindow.saying(st);
            if (line != null) {
                status.setText(line);
            }
        });
        frame.removeCallbacks(clock);
        frame.post(clock); // the clock counts live while the post goes out
        if (running) {
            return;
        }
        running = true;
        final String camp = getIntent().getStringExtra(CAMPAIGN), item = getIntent().getStringExtra(ITEM);
        if (!GOING.add(camp + "/" + item)) {
            status.setText("This post is already going out. It finishes on its own; you can close this.");
            return;
        }
        final Context app = getApplicationContext();
        ai.ibiko.Background.job(() -> {
            CampaignRunner.OnScreen got;
            try {
                got = CampaignRunner.postOnScreen(app, camp, item, line -> runOnUiThread(() -> status.setText(line)));
            } catch (RuntimeException e) {
                // a failure on this thread would close the whole app: it is said here instead
                got = null;
                final String why = "It didn't go out (" + e.getClass().getSimpleName() + "). Close this and try again.";
                runOnUiThread(() -> status.setText(why));
            } finally {
                GOING.remove(camp + "/" + item);
            }
            final CampaignRunner.OnScreen done = got;
            finished = true; // the clock stops where it is
            if (done == null) {
                return;
            }
            runOnUiThread(() -> {
                status.setText(done.said);
                if (done.posted) {
                    showSteps(PostWindow.STEPS.length);
                    frame.postDelayed(this::finish, 2500); // seen it go out: back to where the person was
                } else if (done.network != null) {
                    shareInstead.setVisibility(android.view.View.VISIBLE);
                    shareInstead.setOnClickListener(v -> {
                        startActivity(PostShareActivity.intent(this, camp, item, done.network));
                        finish();
                    });
                }
            });
        }, "ibiko-posting").start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        PostWindow.detach(frame); // a post still running finishes in a hidden page
        PostWindow.watch(null);
        frame.removeCallbacks(clock);
    }

    private final long opened = System.currentTimeMillis();
    private TextView meter;

    /** Every second: the time so far, and for a video how much of it is up (the bytes the app sent against its size). */
    private final Runnable clock = new Runnable() {
        @Override
        public void run() {
            if (meter == null) {
                meter = Ui.text(PostingActivity.this, "", 13, Ui.TEXT, false);
                meter.setTag("posting_meter");
                ((android.view.ViewGroup) status.getParent()).addView(meter,
                        ((android.view.ViewGroup) status.getParent()).indexOfChild(status) + 1);
            }
            ai.ibiko.social.UploadMeter up = ai.ibiko.social.UploadMeter.current();
            String time = ai.ibiko.social.campaign.LiveMaking.elapsed(System.currentTimeMillis() - opened);
            if (!finished) {
                meter.setText(up != null ? up.words() + " \u00B7 " + time : "Time so far " + time);
            }
            if (!finished) {
                frame.postDelayed(this, 1000);
            }
        }
    };

    /** The steps: done ones green with a tick, the one under way amber, the rest dim. */
    private void showSteps(int done) {
        for (int i = 0; i < steps.length; i++) {
            boolean ok = i < done, now = i == done;
            steps[i].setText((now ? "• " : "") + PostWindow.step(i));
            Ui.mark(steps[i], ok ? Boolean.TRUE : null);
            steps[i].setTextColor(ok ? Ui.GREEN : now ? Ui.AMBER : Ui.SUB);
            steps[i].setBackground(Ui.round(this, ok ? 0x225FB37F : now ? 0x22E8B04A : Ui.SURFACE, now ? Ui.AMBER : 0, 12));
        }
    }
}
