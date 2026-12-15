package ai.ibiko.chat.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * The loading placeholder while a picture is made: a rounded card with a soft light sweeping across it, as most apps
 * show while content loads. It runs only while it is on screen, and stands still when the phone's animations are off
 * (Settings › Accessibility › Remove animations).
 */
public final class Shimmer extends View {
    /** Shown under a longer job: the phone may pause it if the owner leaves the app. */
    public static final String NOTICE = "Please keep Ibiko open until this finishes. Leaving the app or locking the phone"
            + " can pause or stop the pictures being made.";
    /** One sweep across, in milliseconds. */
    static final long SWEEP_MS = 1300;

    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix move = new Matrix();
    private final RectF box = new RectF();
    private final float radius;
    private ValueAnimator sweep;
    private float at;

    public Shimmer(Context c) {
        super(c);
        radius = Ui.dp(c, 14);
        base.setColor(Ui.CARD);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        int glow = (Ui.TEXT & 0x00FFFFFF) | 0x14000000; // the text colour, faint: light on dark, dark on light
        int none = Ui.TEXT & 0x00FFFFFF;
        light.setShader(new LinearGradient(0, 0, Math.max(1, w * 0.6f), 0, new int[]{none, glow, none}, null,
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            return; // animations are off: a still card
        }
        sweep = ValueAnimator.ofFloat(-0.6f, 1.2f);
        sweep.setDuration(SWEEP_MS);
        sweep.setRepeatCount(ValueAnimator.INFINITE);
        sweep.setInterpolator(new LinearInterpolator());
        sweep.addUpdateListener(a -> {
            at = (float) a.getAnimatedValue();
            invalidate();
        });
        sweep.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (sweep != null) {
            sweep.cancel();
            sweep = null;
        }
        super.onDetachedFromWindow();
    }

    /** Whether the light is sweeping now (tests). */
    boolean running() {
        return sweep != null && sweep.isRunning();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        box.set(0, 0, getWidth(), getHeight());
        canvas.drawRoundRect(box, radius, radius, base);
        if (sweep != null) {
            move.setTranslate(at * getWidth(), 0);
            light.getShader().setLocalMatrix(move);
            canvas.drawRoundRect(box, radius, radius, light);
        }
    }

    /**
     * A shimmering card with one line over it ("Drawing the picture…"), to stand where a picture will be. The line is
     * what TalkBack reads.
     */
    public static FrameLayout card(Context c, String line, int heightDp) {
        FrameLayout f = new FrameLayout(c);
        f.addView(new Shimmer(c), new FrameLayout.LayoutParams(-1, Ui.dp(c, heightDp)));
        TextView t = Ui.text(c, line, 13, Ui.SUB, false);
        t.setGravity(Gravity.CENTER);
        f.addView(t, new FrameLayout.LayoutParams(-1, Ui.dp(c, heightDp), Gravity.CENTER));
        f.setContentDescription(line);
        f.setTag("shimmer");
        return f;
    }

    /**
     * The "working on it" card for a longer job (planning a campaign): a spinner, the step now, and three shimmering
     * picture tiles below. {@link #step} changes the line.
     */
    public static LinearLayout working(Context c, String line) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(c, 16);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(Ui.round(c, Ui.SURFACE, Ui.BORDER, 16));
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar spin = new ProgressBar(c);
        spin.setIndeterminate(true);
        spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        row.addView(spin, new LinearLayout.LayoutParams(Ui.dp(c, 28), Ui.dp(c, 28)));
        TextView t = Ui.text(c, line, 15, Ui.TEXT, true);
        t.setTag("working_line");
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); // TalkBack reads each new step
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = Ui.dp(c, 12);
        row.addView(t, tl);
        card.addView(row);
        // the job runs while the app is open: leaving it can pause or stop the pictures being made
        TextView notice = Ui.text(c, NOTICE, 13, Ui.SUB, false);
        notice.setTag("working_notice");
        card.addView(notice, Ui.wide(c, 8));
        LinearLayout tiles = new LinearLayout(c);
        for (int i = 0; i < 3; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(c, 72), 1f);
            if (i > 0) {
                lp.leftMargin = Ui.dp(c, 8);
            }
            tiles.addView(new Shimmer(c), lp);
        }
        card.addView(tiles, Ui.wide(c, 12));
        card.setTag("working");
        return card;
    }

    /** Changes the working card's line to the step now. */
    public static void step(LinearLayout working, String line) {
        if (working == null) {
            return;
        }
        View t = working.findViewWithTag("working_line");
        if (t instanceof TextView) {
            ((TextView) t).setText(line);
        }
    }
}
