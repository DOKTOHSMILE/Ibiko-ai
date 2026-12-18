package ai.ibiko.chat.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.text.DateFormat;
import java.util.List;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Results;

/**
 * A campaign's posts as a grid of their pictures, three across, like a profile: many posts at a glance, each with
 * its day and time and a dot for how it went (green out, amber didn't go out, grey still to go). A tap opens the post
 * full size: the picture, every word, when and where, its responses and link, and what can be done with it.
 */
final class PostGrid {
    private PostGrid() {
    }

    static final int ACROSS = 3;

    /** A square that takes its width as its height. */
    static final class Square extends FrameLayout {
        Square(android.content.Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            // always as tall as wide, at an exact size: measured by its picture instead, a big picture made the tile huge
            int side = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? Ui.dp(getContext(), 120) : MeasureSpec.getSize(widthSpec);
            int exact = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY);
            super.onMeasure(exact, exact);
        }
    }

    /** The grid of {@code items} (in time order), added to {@code into}. */
    static void add(final Activity a, final Campaign c, List<Campaign.Item> items, final Results results, LinearLayout into,
            final Runnable redraw) {
        DateFormat when = new java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.getDefault());
        int gap = Ui.dp(a, 4);
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % ACROSS == 0) {
                row = new LinearLayout(a);
                into.addView(row, Ui.wide(a, i == 0 ? 8 : 0));
            }
            final Campaign.Item it = items.get(i);
            View tile = tile(a, c, it, when.format(new java.util.Date(it.at)), CampaignRunner.showsPicture(c, it));
            tile.setOnClickListener(v -> open(a, c, it, results, redraw));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMargins(i % ACROSS == 0 ? 0 : gap / 2, 0, i % ACROSS == ACROSS - 1 ? 0 : gap / 2, gap);
            row.addView(tile, lp);
        }
        if (row != null) {
            for (int k = items.size() % ACROSS; k > 0 && k < ACROSS; k++) {
                row.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f)); // the last row keeps the grid's widths
            }
        }
    }

    /** The colour of a post's state dot. */
    static int stateColor(Campaign.Item it) {
        return it.state == Campaign.State.POSTED && (it.checked == 1 || it.handoff) ? Ui.GREEN
                : it.state == Campaign.State.POSTED ? Ui.AMBER : it.state == Campaign.State.FAILED || it.checked == -1 ? Ui.AMBER : Ui.SUB;
    }

    /** A post's state in words. */
    static String state(Campaign.Item it) {
        return it.state == Campaign.State.POSTED ? (it.handoff ? "Handed to you" : it.checked == 1 ? "Posted and checked" : "Not confirmed yet")
                : it.state == Campaign.State.FAILED ? "Didn't go out" : it.state == Campaign.State.SKIPPED ? "Skipped (a repeat)"
                : it.result.startsWith("waiting") ? "Waiting" : "Planned";
    }

    private static View tile(Activity a, Campaign c, Campaign.Item it, String when, boolean picture) {
        Square sq = new Square(a);
        sq.setBackground(Ui.round(a, Ui.SURFACE, 0, 10));
        sq.setClipToOutline(true);
        ImageView pic = new ImageView(a);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        sq.addView(pic, new FrameLayout.LayoutParams(-1, -1));
        String head = it.headline.isEmpty() ? it.text : it.headline;
        TextView words = Ui.text(a, head.length() > 60 ? head.substring(0, 60) + "…" : head, 12, Ui.TEXT, true);
        words.setGravity(Gravity.CENTER);
        int p = Ui.dp(a, 8);
        words.setPadding(p, p, p, p);
        sq.addView(words, new FrameLayout.LayoutParams(-1, -1));
        TextView label = Ui.text(a, when, 10, 0xFFFFFFFF, true);
        label.setPadding(Ui.dp(a, 6), Ui.dp(a, 3), Ui.dp(a, 6), Ui.dp(a, 3));
        label.setBackgroundColor(0x99000000);
        label.setSingleLine(true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        sq.addView(label, lp);
        View dot = new View(a);
        dot.setBackground(Ui.round(a, stateColor(it), 0, 6));
        int d = Ui.dp(a, 10);
        FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(d, d, Gravity.TOP | Gravity.END);
        dp.setMargins(0, Ui.dp(a, 6), Ui.dp(a, 6), 0);
        sq.addView(dot, dp);
        sq.setContentDescription(when + ", " + state(it) + ". " + it.text);
        Ui.press(sq);
        if (picture) {
            thumb(a, pic, words, it.imagePath, 360); // a text-only post shows its words, not a picture it won't carry
        }
        if (CampaignRunner.isVideo(c, it)) {
            // a video post looks like a video: its own first frame, a play button and its length
            VideoTile.dress(a, sq, pic, words, CampaignRunner.madeVideo(a, c, it), false, Ui.dp(a, 20), it.id);
            sq.setContentDescription("Video. " + sq.getContentDescription());
        }
        return sq;
    }

    /** The picture, decoded small off the main thread; the headline stays shown until (unless) there is one. */
    static void thumb(final Activity a, final ImageView into, final View instead, final String path, final int side) {
        if (path == null || path.isEmpty() || !new File(path).isFile()) {
            return;
        }
        ai.ibiko.Background.job(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int scale = 1;
            while (o.outWidth / (scale * 2) >= side && o.outHeight / (scale * 2) >= side) {
                scale *= 2;
            }
            BitmapFactory.Options load = new BitmapFactory.Options();
            load.inSampleSize = scale;
            final Bitmap b = BitmapFactory.decodeFile(path, load);
            if (b != null) {
                a.runOnUiThread(() -> {
                    into.setImageBitmap(b);
                    if (instead != null) {
                        instead.setVisibility(View.GONE);
                    }
                });
            }
        }, "ibiko-post-thumb").start();
    }

    /** One post, full size, with what can be done with it. */
    static void open(final Activity a, final Campaign c, final Campaign.Item it, Results results, final Runnable redraw) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        // the picture at its own shape, at most about half the screen tall, never past the sheet; tap for full screen
        FrameLayout sq = new FrameLayout(a);
        sq.setBackground(Ui.round(a, Ui.SURFACE, 0, 14));
        sq.setClipToOutline(true);
        sq.setMinimumHeight(Ui.dp(a, 160));
        final ImageView pic = new ImageView(a);
        pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pic.setAdjustViewBounds(true);
        pic.setMaxHeight((int) (a.getResources().getDisplayMetrics().heightPixels * 0.5f));
        pic.setContentDescription("The post's picture. Tap to open it full screen.");
        sq.addView(pic, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        final TextView drawing = Ui.text(a, !(new File(it.imagePath).isFile()) && !it.imageHtml.isEmpty() ? "Drawing the picture…" : "No picture", 13, Ui.SUB, false);
        drawing.setGravity(Gravity.CENTER);
        sq.addView(drawing, new FrameLayout.LayoutParams(-1, Ui.dp(a, 160), Gravity.CENTER));
        final boolean video = CampaignRunner.isVideo(c, it);
        pic.setOnClickListener(v -> {
            if (video) {
                TextView play = box.findViewWithTag("post_play_video");
                if (play != null) {
                    play.performClick(); // the picture is the video's poster: a tap plays the clip
                    return;
                }
            }
            File made = video ? CampaignRunner.madeVideo(a, c, it) : null;
            if (made != null) {
                VideoTile.play(a, made, it.headline); // a video plays; a picture opens full screen
                return;
            }
            String path = !it.imagePath.isEmpty() ? it.imagePath : null;
            if (path != null && new File(path).isFile()) {
                a.startActivity(new Intent(a, ImageViewActivity.class).putExtra(ImageViewActivity.EXTRA_PATH, path));
            }
        });
        box.addView(sq, new LinearLayout.LayoutParams(-1, -2));
        if (video) {
            VideoTile.dress(a, sq, pic, drawing, CampaignRunner.madeVideo(a, c, it), true, 0, it.id);
        }
        if (!CampaignRunner.showsPicture(c, it)) {
            drawing.setText("Text only: this post goes out as words, no picture");
        } else if (!it.imagePath.isEmpty() && new File(it.imagePath).isFile()) {
            thumb(a, pic, drawing, it.imagePath, 1080);
        } else if (!it.imageHtml.isEmpty()) {
            // a shimmering card under "Drawing the picture…" while it is made, and the making live under it
            final Shimmer wait = new Shimmer(a);
            wait.setTag("post_drawing");
            sq.addView(wait, 0, new FrameLayout.LayoutParams(-1, Ui.dp(a, 160), Gravity.CENTER));
            final LiveMakingView live = new LiveMakingView(a, it.id, false, true, null);
            box.addView(live, Ui.wide(a, 10));
            final android.content.Context app = a.getApplicationContext();
            ai.ibiko.Background.job(() -> {
                File f = CampaignRunner.pictureOf(app, c, it); // drawn now, kept for the post
                a.runOnUiThread(() -> {
                    sq.removeView(wait);
                    box.removeView(live);
                    if (f != null) {
                        thumb(a, pic, drawing, f.getPath(), 1080);
                    } else {
                        drawing.setText("The picture couldn't be drawn");
                    }
                });
            }, "ibiko-post-draw").start();
        }
        DateFormat when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        TextView meta = Ui.text(a, when.format(new java.util.Date(it.at)) + " · " + CampaignRunner.shown(it.network) + " · " + c.formatOf(it) + " · " + state(it),
                13, stateColor(it), true);
        box.addView(meta, Ui.wide(a, 12));
        TextView words = Ui.text(a, it.text, 15, Ui.TEXT, false);
        words.setTextIsSelectable(true);
        box.addView(words, Ui.wide(a, 8));
        final String code = it.code();
        TextView id = Ui.text(a, "Post ID " + code + " \u00B7 tap to copy", 12, Ui.SUB, false);
        id.setOnClickListener(v -> {
            android.content.ClipboardManager cb = a.getSystemService(android.content.ClipboardManager.class);
            if (cb != null) {
                cb.setPrimaryClip(android.content.ClipData.newPlainText("Post ID", code));
                android.widget.Toast.makeText(a, code + " copied", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        box.addView(id, Ui.wide(a, 6));
        if (it.state == Campaign.State.POSTED && !it.handoff) {
            Results.Count n = results.of(it.id);
            box.addView(Ui.text(a, n.reactions + (n.reactions == 1 ? " reaction" : " reactions") + " · " + n.talk
                    + (n.talk == 1 ? " comment or share" : " comments or shares")
                    + (n.views > 0 ? " · " + String.format(java.util.Locale.US, "%,d", n.views) + (n.views == 1 ? " view" : " views") : ""),
                    13, Ui.SUB, false), Ui.wide(a, 8));
        } else if (!it.result.isEmpty()) {
            box.addView(Ui.text(a, it.result.replaceFirst("^waiting:\\s*", ""), 13, Ui.SUB, false), Ui.wide(a, 8));
        }
        final Dialog[] sheet = new Dialog[1];
        if (CampaignRunner.isVideo(c, it)) {
            // made ahead in the background; if it isn't ready yet, this makes it now
            File ready = CampaignRunner.madeVideo(a, c, it);
            final TextView play = Ui.button(a, ready != null ? "Play video" : "Make the video now", true);
            play.setTag("post_play_video");
            play.setOnClickListener(v -> previewVideo(a, c, it, play));
            box.addView(play, Ui.wide(a, 12));
        }
        // not seen on the network yet: one tap looks now instead of waiting for Ibiko's next round
        if (c.deletedAt == 0 && CampaignRunner.unconfirmed(it)) {
            TextView check = Ui.button(a, "Check if it's posted", false);
            check.setTag("post_check_now");
            check.setOnClickListener(v -> checkNow(a, c, it, check, () -> {
                if (sheet[0] != null) {
                    sheet[0].dismiss();
                }
                if (redraw != null) {
                    redraw.run();
                }
            }));
            box.addView(check, Ui.wide(a, 12));
        }
        LinearLayout acts = new LinearLayout(a);
        if (!it.url.isEmpty()) {
            TextView go = Ui.button(a, "Open the post", false);
            go.setOnClickListener(v -> {
                try {
                    a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(it.url)));
                } catch (RuntimeException ignored) {
                    // no browser
                }
            });
            acts.addView(go, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        // a deleted campaign's posts are its history: an edit here saved it back among the live campaigns, to post again
        final boolean live = c.deletedAt == 0;
        if (live && it.state == Campaign.State.FAILED && !it.handoff) {
            TextView again = Ui.button(a, "Post it on screen", true);
            again.setOnClickListener(v -> {
                if (sheet[0] != null) {
                    sheet[0].dismiss();
                }
                a.startActivity(PostingActivity.intent(a, c.id, it.id));
            });
            acts.addView(again, gapped(a, acts));
        }
        if (live) {
            TextView more = Ui.button(a, "Edit, share…", false);
            more.setOnClickListener(v -> {
                if (sheet[0] != null) {
                    sheet[0].dismiss();
                }
                PostActions.menu(a, c, it, redraw);
            });
            acts.addView(more, gapped(a, acts));
        }
        if (acts.getChildCount() > 0) {
            box.addView(acts, Ui.wide(a, 14));
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(a); // a long post scrolls; the sheet stays on screen
        scroll.addView(box);
        sheet[0] = BottomSheet.showView(a, "Post", scroll);
    }

    /** Looks on the network for the post now and says what was found; {@code done} redraws the screen after. */
    static void checkNow(final Activity a, final Campaign c, final Campaign.Item it, final TextView button, final Runnable done) {
        button.setEnabled(false);
        button.setText("Looking on " + CampaignRunner.shown(it.network) + "\u2026");
        final android.content.Context app = a.getApplicationContext();
        ai.ibiko.Background.job(() -> {
            Boolean found;
            try {
                found = CampaignRunner.lookAgain(app, c, it);
            } catch (RuntimeException e) {
                found = null;
            }
            final Boolean f = found;
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) {
                    return;
                }
                android.widget.Toast.makeText(a, checkSaid(f, CampaignRunner.shown(it.network)), android.widget.Toast.LENGTH_LONG).show();
                done.run();
            });
        }, "ibiko-post-check").start();
    }

    /** What a Check says: found, not there, or couldn't tell (and why it may be). */
    static String checkSaid(Boolean found, String network) {
        if (Boolean.TRUE.equals(found)) {
            return "It's on " + network + ". Marked posted and checked.";
        }
        if (Boolean.FALSE.equals(found)) {
            return "It isn't on your " + network + " profile. Look there, or post it again from this post.";
        }
        return "Ibiko couldn't tell yet: check you're online and signed in to " + network + ", then try again.";
    }

    private static LinearLayout.LayoutParams gapped(Activity a, LinearLayout row) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginStart(row.getChildCount() > 0 ? Ui.dp(a, 8) : 0);
        return lp;
    }

    /** Makes the post's video (kept, so posting reuses it) and plays it. */
    static void previewVideo(final android.app.Activity a, final Campaign c, final Campaign.Item it, final TextView button) {
        File ready = CampaignRunner.madeVideo(a, c, it);
        if (ready != null) {
            VideoTile.play(a, ready, it.headline);
            return;
        }
        // the video builds on screen: its frames as they are drawn, the step, how far along, tips while it works
        ai.ibiko.social.campaign.LiveMaking.State going = ai.ibiko.social.campaign.LiveMaking.of(it.id);
        final boolean already = going != null && !going.finished; // made ahead in the background now: watch that one
        button.setVisibility(android.view.View.GONE);
        final android.view.ViewGroup holder = (android.view.ViewGroup) button.getParent();
        final LiveMakingView[] live = new LiveMakingView[1];
        live[0] = new LiveMakingView(a, it.id, true, !already, ok -> {
            if (!already) {
                return; // this screen's own making ends below, with the file in hand
            }
            holder.removeView(live[0]);
            button.setVisibility(android.view.View.VISIBLE);
            File made = CampaignRunner.madeVideo(a, c, it);
            button.setText(made != null ? "Play video" : "Make the video now");
            if (made != null) {
                VideoTile.play(a, made, it.headline);
            }
        });
        if (holder != null) {
            holder.addView(live[0], holder.indexOfChild(button), Ui.wide(a, 12));
        }
        if (already) {
            return;
        }
        final android.content.Context app = a.getApplicationContext();
        ai.ibiko.Background.job(() -> {
            File f;
            try {
                f = CampaignRunner.videoOf(app, c, it);
            } catch (RuntimeException e) {
                f = null;
            }
            final File video = f;
            a.runOnUiThread(() -> {
                Runnable back = () -> {
                    if (holder != null) {
                        holder.removeView(live[0]);
                    }
                    button.setVisibility(android.view.View.VISIBLE);
                    button.setEnabled(true);
                    button.setText(video != null ? "Play video" : "Make the video now");
                };
                if (video == null || !video.isFile()) {
                    back.run();
                    android.widget.Toast.makeText(a, "The video couldn't be made. Its picture posts instead.",
                            android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                live[0].postDelayed(() -> { // the cheer shows a moment, then it plays
                    back.run();
                    if (!a.isFinishing()) {
                        VideoTile.play(a, video, it.headline);
                    }
                }, 900);
            });
        }, "ibiko-video-preview").start();
    }
}
