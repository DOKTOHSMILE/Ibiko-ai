package ai.ibiko.chat.ui;

import android.app.Activity;
import android.graphics.BitmapFactory;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;

import ai.ibiko.social.campaign.CampaignArt;

/**
 * The logo as posters show it (on its white tile), with a slider for the space around it: none (the logo fills the
 * tile) up to a wide margin. Also changes or removes it.
 */
public final class LogoViewer {
    private LogoViewer() {
    }

    /** Shows {@code logo}; {@code another} picks a new one; {@code changed} runs after a save or removal. */
    public static void show(final Activity a, final File logo, final Runnable another, final Runnable changed) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 20);
        box.setPadding(p, Ui.dp(a, 8), p, 0);
        final int side = Ui.dp(a, 140);
        final FrameLayout tile = new FrameLayout(a);
        tile.setBackground(Ui.round(a, 0xFFFFFFFF, Ui.LINE, 28));
        tile.setClipToOutline(true);
        final ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setImageBitmap(BitmapFactory.decodeFile(logo.getPath()));
        img.setContentDescription("Your logo as posters show it");
        tile.addView(img, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(side, side);
        tl.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(tile, tl);
        final int[] pad = {CampaignArt.logoPad(logo)};
        final TextView label = Ui.text(a, "", 14, Ui.TEXT, true);
        label.setId(android.view.View.generateViewId());
        box.addView(label, Ui.wide(a, 16));
        final SeekBar slider = new SeekBar(a);
        slider.setTag("logo_pad");
        slider.setMax(30);
        slider.setProgress(pad[0]);
        slider.setMinimumHeight(Ui.dp(a, 48));
        slider.setContentDescription("Space around the logo");
        label.setLabelFor(slider.getId());
        box.addView(slider, Ui.wide(a, 4));
        final Runnable draw = () -> {
            int in = side * pad[0] / 100;
            img.setPadding(in, in, in, in);
            label.setText("Space around the logo: " + (pad[0] == 0 ? "none" : pad[0] + "%"));
        };
        draw.run();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                pad[0] = v;
                draw.run();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        TextView none = Ui.button(a, "No space", false);
        none.setOnClickListener(v -> slider.setProgress(0));
        box.addView(none, Ui.wide(a, 8));
        new androidx.appcompat.app.AlertDialog.Builder(a).setTitle("Your logo").setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    CampaignArt.setLogoPad(logo, pad[0]);
                    if (changed != null) {
                        changed.run();
                    }
                })
                .setNeutralButton("Remove", (d, w) -> {
                    CampaignArt.removeLogo(logo);
                    if (changed != null) {
                        changed.run();
                    }
                })
                .setNegativeButton("Choose another", (d, w) -> another.run())
                .show();
    }
}
