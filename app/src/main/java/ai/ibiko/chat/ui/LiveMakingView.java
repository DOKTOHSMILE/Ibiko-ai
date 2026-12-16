package ai.ibiko.chat.ui;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import ai.ibiko.social.campaign.LiveMaking;

/**
 * A post's picture or video being made, shown as it happens: the video's frames appear as they are drawn (the picture
 * fills in when it is ready), under a light sweeping across, with the step it is on, how far along it is, the time so far
 * and about how long is left, and a new tip every few seconds. When it is done the result pops in with a short cheer.
 * It reads {@link LiveMaking} a few times a second while it is on screen; nothing runs once it is gone.
 */
final class LiveMakingView extends LinearLayout {
    /** Runs once the making has finished: true when it worked. */
    interface Done {
        void finished(boolean ok);
    }

    private final String item;
    private final ImageView frame;
    private final TextView stage, numbers, tip;
    private final ProgressBar bar;
    private final Sweep sweep;
    private final Done done;
    private Object shown;
    private String lastTip = "";
    private boolean over;
    private final long opened = System.currentTimeMillis();
    /** A new making is about to start: one that finished before this opened is an old one, not this. */
    private final boolean fresh;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            update();
            if (!over && isAttachedToWindow()) {
                postDelayed(this, 250);
            }
        }
    };

    LiveMakingView(Activity a, String item, boolean video, boolean fresh, Done done) {
        super(a);
        this.item = item;
        this.fresh = fresh;
        this.done = done;
        setOrientation(VERTICAL);
        setTag("live_making");
        int pad = Ui.dp(a, 12);
        setPadding(pad, pad, pad, pad);
        setBackground(Ui.round(a, Ui.CARD, Ui.BORDER, 16));

        FrameLayout stageBox = new FrameLayout(a);
        frame = new ImageView(a);
        frame.setScaleType(ImageView.ScaleType.FIT_CENTER);
        frame.setBackground(Ui.round(a, 0xFF101820, 0, 12));
        frame.setClipToOutline(true);
        frame.setTag("live_frame");
        frame.setContentDescription(video ? "The video as it is being made" : "The picture being made");
        stageBox.addView(frame, new FrameLayout.LayoutParams(-1, -1));
        sweep = new Sweep(a);
        stageBox.addView(sweep, new FrameLayout.LayoutParams(-1, -1));
        TextView badge = Ui.text(a, video ? "MAKING YOUR VIDEO" : "MAKING YOUR PICTURE", 11, 0xFFFFFFFF, true);
        badge.setPadding(Ui.dp(a, 8), Ui.dp(a, 3), Ui.dp(a, 8), Ui.dp(a, 3));
        badge.setBackground(Ui.round(a, 0xCCE5484D, 0, 10));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        bp.setMargins(Ui.dp(a, 8), Ui.dp(a, 8), 0, 0);
        stageBox.addView(badge, bp);
        ObjectAnimator pulse = ObjectAnimator.ofFloat(badge, View.ALPHA, 1f, 0.45f); // a live dot's breathing
        pulse.setDuration(900);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.start();
        addView(stageBox, new LinearLayout.LayoutParams(-1, Ui.dp(a, 260)));

        stage = Ui.text(a, "Getting ready", 16, Ui.TEXT, true);
        stage.setTag("live_stage");
        addView(stage, Ui.wide(a, 12));
        bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setIndeterminate(true);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        bar.setTag("live_bar");
        addView(bar, Ui.wide(a, 8));
        numbers = Ui.text(a, "", 13, Ui.SUB, false);
        numbers.setTag("live_numbers");
        addView(numbers, Ui.wide(a, 4));
        tip = Ui.text(a, "", 14, Ui.TEXT, false);
        tip.setTag("live_tip");
        tip.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8));
        tip.setBackground(Ui.round(a, Ui.CARD_ON, 0, 10));
        addView(tip, Ui.wide(a, 10));
        addView(Ui.text(a, "You can leave this screen: it keeps going, and the post shows it when it's ready.", 12, Ui.SUB, false),
                Ui.wide(a, 8));
        update();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        removeCallbacks(tick);
        post(tick);
        sweep.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        sweep.stop();
        super.onDetachedFromWindow();
    }

    /** Reads the making now and shows it. */
    void update() {
        LiveMaking.State s = LiveMaking.of(item);
        if (s != null && fresh && s.finished && s.started < opened - 1000) {
            s = null; // the last making's end; this one hasn't started yet
        }
        long since = System.currentTimeMillis() - (s == null ? opened : s.started);
        if (s != null) {
            stage.setText(s.stage + (s.finished ? "" : "…"));
            if (s.done >= 0) {
                bar.setIndeterminate(false);
                bar.setProgress(Math.round(s.done * 1000));
            }
            String left = LiveMaking.left(since, s.done);
            numbers.setText(LiveMaking.percent(s.done) + (s.done >= 0 ? " · " : "") + LiveMaking.elapsed(since)
                    + (left.isEmpty() ? "" : " · " + left));
            Object p = s.preview;
            if (p instanceof Bitmap && p != shown) {
                shown = p;
                frame.setImageBitmap((Bitmap) p); // the newest frame of the video as it builds
            }
            if (s.finished && !over) {
                over = true;
                sweep.stop();
                bar.setIndeterminate(false);
                bar.setProgress(s.ok ? 1000 : bar.getProgress());
                if (s.ok) { // a little cheer: the frame pops
                    frame.animate().scaleX(1.04f).scaleY(1.04f).setDuration(160)
                            .withEndAction(() -> frame.animate().scaleX(1f).scaleY(1f).setDuration(220).start()).start();
                }
                if (done != null) {
                    final boolean ok = s.ok;
                    postDelayed(() -> done.finished(ok), s.ok ? 700 : 0);
                }
                return;
            }
        } else {
            numbers.setText(LiveMaking.elapsed(since));
        }
        String t = LiveMaking.tip(item, since / 1000);
        if (!t.equals(lastTip)) { // a new tip fades in
            lastTip = t;
            tip.setAlpha(0f);
            tip.setText(t);
            tip.animate().alpha(1f).setDuration(400).start();
        }
    }

    /** A band of light sweeping across the frame while it is being made. */
    private static final class Sweep extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ValueAnimator run;
        private float at;

        Sweep(Activity a) {
            super(a);
        }

        void start() {
            stop();
            run = ValueAnimator.ofFloat(-0.4f, 1.4f);
            run.setDuration(1600);
            run.setRepeatCount(ValueAnimator.INFINITE);
            run.addUpdateListener(v -> {
                at = (float) v.getAnimatedValue();
                invalidate();
            });
            run.start();
        }

        void stop() {
            if (run != null) {
                run.cancel();
                run = null;
            }
            at = -2f;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            if (at < -1f || getWidth() == 0) {
                return;
            }
            float x = at * getWidth(), band = getWidth() * 0.35f;
            paint.setShader(new LinearGradient(x - band, 0, x + band, getHeight() * 0.3f,
                    new int[] {0x00FFFFFF, 0x33FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
        }
    }
}
