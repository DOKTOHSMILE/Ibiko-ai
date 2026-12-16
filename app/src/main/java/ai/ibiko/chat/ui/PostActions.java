package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Intent;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/**
 * What can be done with one planned post, from the plan's review and from a running campaign's posts: see its
 * picture, change its words, take it out, share it from an app, or post it although its network's rules are against
 * it. A change is saved at once; a post that already went out can only be shared.
 */
final class PostActions {
    private PostActions() {
    }

    static final String MAKE_AS = "Make this post as\u2026 (now ";

    /** Picture, video or text for this one post; "Like the campaign" goes back to the campaign's own. */
    static void chooseFormat(final Activity a, final Campaign c, final Campaign.Item it, final Runnable redraw) {
        final String[] values = { Campaign.FORMAT_PICTURE, Campaign.FORMAT_VIDEO, Campaign.FORMAT_TEXT, "" };
        String[] shown = { "A picture", "A short video", "Text only" + (CampaignRunner.needsPictureOn(it.network) ? " (" 
                + CampaignRunner.shown(it.network) + " keeps a picture)" : ""), "Like the campaign (" + c.format().toLowerCase(java.util.Locale.ROOT) + ")" };
        int at = java.util.Arrays.asList(values).indexOf(it.format);
        Choice.show(a, "Make this post as", shown, at, which -> {
                    it.format = values[which];
                    if (Campaign.FORMAT_VIDEO.equals(it.format) && musicOff(c)) {
                        c.music = "upbeat";
                    }
                    save(a, c, redraw);
                });
    }

    private static boolean musicOff(Campaign c) {
        return "none".equals(c.music) && c.song.isEmpty();
    }

    static final String EVERY_SIZE = "Save it in every size (feed, story, banner, thumbnail, flyer)";
    static final String SCENES = "Edit the video's scenes";
    static final String EVERY_VIDEO = "Save the video in every size (vertical, landscape, feed, square)";

    /** The post's video made in every format and saved to the gallery. Off the main thread: it takes a while. */
    static void everyVideo(final Activity a, final Campaign c, final Campaign.Item it) {
        Toast.makeText(a, "Making the video in " + ai.ibiko.social.campaign.VideoPlan.FORMATS.length + " sizes. This takes a few minutes\u2026",
                Toast.LENGTH_LONG).show();
        final android.content.Context app = a.getApplicationContext();
        ai.ibiko.Background.job(() -> {
            int saved = 0;
            for (java.io.File f : CampaignRunner.videoSizes(app, c, it)) {
                if (PostShareActivity.videoToGallery(app, f)) {
                    saved++;
                }
            }
            final int n = saved;
            a.runOnUiThread(() -> Toast.makeText(a, n == 0 ? "The videos couldn't be made. Try again."
                    : n + " videos saved to your gallery (Movies).", Toast.LENGTH_LONG).show());
        }, "ibiko-every-video").start();
    }

    /** The post's poster drawn for every platform's size and saved to the gallery. Off the main thread. */
    static void everySize(final Activity a, final Campaign c, final Campaign.Item it) {
        Toast.makeText(a, "Drawing " + ai.ibiko.social.campaign.AdPoster.SIZES.length + " sizes\u2026", Toast.LENGTH_SHORT).show();
        final android.content.Context app = a.getApplicationContext();
        ai.ibiko.Background.job(() -> {
            int saved = 0;
            ai.ibiko.social.campaign.AdPoster.Art art = ai.ibiko.social.campaign.CampaignArt.art(app, c, it);
            java.io.File dir = new java.io.File(new java.io.File(new java.io.File(app.getFilesDir(), "campaigns"), ai.ibiko.social.campaign.Catalog.safe(c.id)), "sizes");
            dir.mkdirs();
            for (Object[] z : ai.ibiko.social.campaign.AdPoster.SIZES) {
                int w = (Integer) z[1], h = (Integer) z[2];
                String html = ai.ibiko.social.campaign.AdPoster.make(c, it, art, w, h);
                html = ai.ibiko.social.campaign.CampaignArt.inline(app, c, CampaignRunner.catalog(app, c).inline(html));
                java.io.File f = ai.ibiko.social.campaign.CampaignImage.render(app, html,
                        new java.io.File(dir, ai.ibiko.social.campaign.Catalog.safe(it.id) + "-" + w + "x" + h + ".jpg"), w, h);
                if (f != null && PostShareActivity.toGallery(app, f)) {
                    saved++;
                }
            }
            final int n = saved;
            a.runOnUiThread(() -> Toast.makeText(a, n == 0 ? "The sizes couldn't be drawn. Try again."
                    : n + " sizes saved to your gallery (Pictures).", Toast.LENGTH_LONG).show());
        }, "ibiko-every-size").start();
    }

    static final String OPEN = "Open the post on ";

    /** The post's facts above its menu: where, state, when, link, campaign, product, theme, format and what happened. */
    static android.view.View details(Activity a, Campaign c, Campaign.Item it) {
        ai.ibiko.social.SocialAccounts.Account acc = ai.ibiko.social.SocialWeb.accounts(a).get(it.account);
        String product = "";
        for (ai.ibiko.social.campaign.Product p : CampaignRunner.catalog(a, c).all()) {
            if (!it.product.isEmpty() && it.product.equals(p.id)) {
                product = p.name;
            }
        }
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 20);
        box.setPadding(pad, pad, pad, Ui.dp(a, 8));
        box.setTag("post_details");
        String words = it.text.replaceAll("\\s+", " ").trim();
        box.addView(Ui.text(a, words.length() > 140 ? words.substring(0, 140) + "\u2026" : words, 15, Ui.TEXT, true));
        for (String[] row : ai.ibiko.social.campaign.PostDetails.of(c, it, acc == null ? "" : acc.label, product,
                java.util.TimeZone.getDefault())) {
            TextView t = Ui.text(a, row[0] + ":  " + row[1], 13, "Link".equals(row[0]) && !it.url.isEmpty() ? Ui.ACCENT : Ui.SUB, false);
            if ("Link".equals(row[0])) {
                t.setTag("post_link");
                t.setOnClickListener(v -> openPost(a, c, it, null));
            }
            box.addView(t, Ui.wide(a, 6));
        }
        return box;
    }

    static void copy(Activity a, String text) {
        android.content.ClipboardManager cb = a.getSystemService(android.content.ClipboardManager.class);
        if (cb != null) {
            cb.setPrimaryClip(android.content.ClipData.newPlainText("Ibiko", text));
            Toast.makeText(a, "Copied.", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Opens the post on its network: its own link when kept, else Ibiko looks for it on the account's profile (and keeps
     * the link it finds); when it can't be found, the profile or a search for its words opens instead.
     */
    static void openPost(final Activity a, final Campaign c, final Campaign.Item it, final Runnable redraw) {
        if (!it.url.isEmpty()) {
            view(a, it.url);
            return;
        }
        Toast.makeText(a, "Finding the post\u2026", Toast.LENGTH_SHORT).show();
        final android.content.Context app = a.getApplicationContext();
        ai.ibiko.Background.job(() -> {
            String found = null;
            try {
                found = CampaignRunner.findLink(app, c, it);
            } catch (RuntimeException ignored) {
                // not signed in or the page didn't load: the profile opens instead
            }
            final String url = found;
            final String look = url == null ? CampaignRunner.whereToLook(app, it) : url;
            a.runOnUiThread(() -> {
                if (url == null) {
                    Toast.makeText(a, "Its link wasn't found yet, so your profile opens. Ibiko keeps looking.", Toast.LENGTH_LONG).show();
                } else if (redraw != null) {
                    redraw.run();
                }
                view(a, look);
            });
        }, "ibiko-find-post").start();
    }

    private static void view(Activity a, String url) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (RuntimeException e) {
            Toast.makeText(a, "No browser to open it in.", Toast.LENGTH_SHORT).show();
        }
    }

    static final String PHOTO_PLAIN = "Post my photo as it is (no banner)", PHOTO_BANNER = "Put my photo in a banner with the sale details";

    static void menu(final Activity a, final Campaign c, final Campaign.Item it, final Runnable redraw) {
        final List<String> labels = new ArrayList<String>();
        boolean planned = it.state == Campaign.State.PLANNED || it.state == Campaign.State.FAILED;
        if (!it.imageHtml.isEmpty()) {
            labels.add("See its picture");
        }
        if (c.posters && !it.own) {
            labels.add(EVERY_SIZE);
        }
        if (CampaignRunner.isVideo(c, it) && !it.own) {
            if (planned) {
                labels.add(SCENES);
            }
            labels.add(EVERY_VIDEO);
        }
        if (planned) {
            labels.add("Edit the words");
            labels.add("Change the date and time");
            labels.add("New picture");
            if (!it.ownPhoto.isEmpty()) {
                labels.add(PHOTO_PLAIN);
            } else if (it.own && !it.imagePath.isEmpty() && !ai.ibiko.social.campaign.CampaignMedia.moving(it.imagePath)) {
                labels.add(PHOTO_BANNER);
            }
            labels.add(MAKE_AS + c.formatOf(it).toLowerCase(java.util.Locale.ROOT) + ")");
            labels.add("Add your photos" + (it.photos.isEmpty() ? "" : " (" + it.photos.size() + " added)"));
            if (!it.photos.isEmpty()) {
                labels.add("Remove the added photos");
            }
        }
        if (it.state == Campaign.State.POSTED && !it.handoff || !it.url.isEmpty()) {
            labels.add(OPEN + CampaignRunner.shown(it.network));
        }
        if (!it.url.isEmpty()) {
            labels.add("Copy the link");
        }
        labels.add("Copy the words");
        if ((it.state == Campaign.State.POSTED || it.state == Campaign.State.SKIPPED) && !it.handoff) {
            labels.add("Post it again");
        }
        if (it.state == Campaign.State.FAILED) {
            labels.add("Try posting it again");
            labels.add("I posted it myself"); // marked posted: not brought up again
        }
        if (it.handoff) {
            labels.add("Share to " + CampaignRunner.shown(it.network) + " now");
        }
        labels.add("Share to WhatsApp Status or a group");
        if (planned) {
            labels.add("Take this post out");
        }
        new androidx.appcompat.app.AlertDialog.Builder(a).setCustomTitle(details(a, c, it))
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    String l = labels.get(which);
                    if (l.equals("Copy the link") || l.equals("Copy the words")) {
                        copy(a, l.equals("Copy the link") ? it.url : it.text);
                        return;
                    }
                    if (l.startsWith("Add your photos")) {
                        PostPhotosActivity.start(a, c, it); // the campaign's screen shows them when it comes back
                        return;
                    }
                    if (l.startsWith(MAKE_AS)) {
                        chooseFormat(a, c, it, redraw);
                        return;
                    }
                    if (l.equals(SCENES)) {
                        StoryboardEditor.open(a, c, it, redraw);
                        return;
                    }
                    if (l.equals(EVERY_VIDEO)) {
                        everyVideo(a, c, it);
                        return;
                    }
                    if (l.equals(EVERY_SIZE)) {
                        everySize(a, c, it);
                        return;
                    }
                    if (l.equals(PHOTO_PLAIN) || l.equals(PHOTO_BANNER)) {
                        if (l.equals(PHOTO_PLAIN)) {
                            ai.ibiko.social.campaign.CampaignMedia.plain(it);
                        } else {
                            ai.ibiko.social.campaign.CampaignMedia.frame(c, it, it.imagePath);
                        }
                        save(a, c, redraw);
                        return;
                    }
                    if (l.equals("Remove the added photos")) {
                        it.photos.clear();
                        save(a, c, redraw);
                        return;
                    }
                    if (l.equals("See its picture")) {
                        a.startActivity(new Intent(a, HtmlViewActivity.class).putExtra(HtmlViewActivity.EXTRA_HTML,
                                CampaignRunner.catalog(a, c).inline(it.imageHtml)));
                    } else if (l.equals("Edit the words")) {
                        edit(a, c, it, redraw);
                    } else if (l.equals("Change the date and time")) {
                        when(a, c, it, redraw);
                    } else if (l.equals("New picture")) {
                        Toast.makeText(a, "Designing a fresh picture\u2026", Toast.LENGTH_SHORT).show();
                        final android.content.Context app = a.getApplicationContext();
                        ai.ibiko.Background.job(() -> {
                            java.io.File made = ai.ibiko.social.campaign.CampaignStudio.newPicture(app, c, it);
                            a.runOnUiThread(() -> {
                                if (made == null) {
                                    Toast.makeText(a, "That picture couldn't be drawn. Try again.", Toast.LENGTH_SHORT).show();
                                }
                                if (redraw != null) {
                                    redraw.run();
                                }
                            });
                        }, "ibiko-new-picture").start();
                    } else if (l.equals("I posted it myself")) {
                        it.state = Campaign.State.POSTED;
                        it.shared = true;
                        it.result = "You posted it yourself.";
                        save(a, c, redraw);
                    } else if (l.startsWith(OPEN)) {
                        openPost(a, c, it, redraw);
                    } else if (l.equals("Try posting it again") || l.equals("Post it again")) {
                        again(a, c, it, redraw);
                    } else if (l.startsWith("Share to WhatsApp")) {
                        a.startActivity(PostShareActivity.intent(a, c.id, it.id, "whatsapp"));
                    } else if (l.startsWith("Share to ")) {
                        a.startActivity(PostShareActivity.intent(a, c.id, it.id, it.network));
                    } else {
                        c.items.remove(it);
                        save(a, c, redraw);
                    }
                })
                .show();
    }

    /** Puts a failed post back to go out at the next run; asks first when it may have gone out after all. */
    static void again(final Activity a, final Campaign c, final Campaign.Item it, final Runnable redraw) {
        Runnable again = () -> {
            CampaignRunner.again(it, System.currentTimeMillis());
            save(a, c, redraw);
            CampaignRunner.arm(a, 0);
        };
        boolean repost = it.state == Campaign.State.POSTED || it.state == Campaign.State.SKIPPED;
        if (repost && it.checked != -1) {
            // the same words twice look like spam to Facebook and X: new words for the same message, unless kept
            new androidx.appcompat.app.AlertDialog.Builder(a)
                    .setTitle("Post it again")
                    .setMessage("New words for the same message stop Facebook and X from treating it as a copy.")
                    .setPositiveButton("Reword it", (d2, w2) -> {
                        Toast.makeText(a, "Rewording\u2026", Toast.LENGTH_SHORT).show();
                        final android.content.Context app = a.getApplicationContext();
                        ai.ibiko.Background.run("ibiko-reword", () -> {
                            final String t = ai.ibiko.social.campaign.CampaignStudio.reworded(app, c, it);
                            a.runOnUiThread(() -> {
                                if (t == null) {
                                    Toast.makeText(a, "It couldn't be reworded; it goes out with its words.", Toast.LENGTH_LONG).show();
                                } else {
                                    it.text = t;
                                }
                                again.run();
                            });
                        });
                    })
                    .setNegativeButton("Same words", (d2, w2) -> again.run())
                    .show();
            return;
        }
        if (it.checked == -1) {
            new androidx.appcompat.app.AlertDialog.Builder(a)
                    .setMessage("Ibiko pressed Post on this one before but couldn't find it on your profile."
                            + " If it did go out, posting again doubles it. Look on your profile first.")
                    .setPositiveButton("Post it again", (d2, w2) -> again.run())
                    .setNegativeButton("Keep it", null)
                    .show();
        } else {
            again.run();
        }
    }

    /** A new date, then a new time, for a post still to go out; never in the past. */
    static void when(final Activity a, final Campaign c, final Campaign.Item it, final Runnable redraw) {
        final java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(Math.max(it.at, System.currentTimeMillis()));
        android.app.DatePickerDialog d = new android.app.DatePickerDialog(a, (v, y, m, day) -> {
            cal.set(y, m, day);
            new android.app.TimePickerDialog(a, (v2, h, min) -> {
                cal.set(java.util.Calendar.HOUR_OF_DAY, h);
                cal.set(java.util.Calendar.MINUTE, min);
                cal.set(java.util.Calendar.SECOND, 0);
                long at = cal.getTimeInMillis();
                if (at < System.currentTimeMillis()) {
                    Toast.makeText(a, "That time has passed: pick a later one.", Toast.LENGTH_SHORT).show();
                    return;
                }
                it.at = at;
                if (it.state == Campaign.State.FAILED) {
                    it.state = Campaign.State.PLANNED; // a new time is a new try
                    it.result = "";
                }
                c.items.sort((x, y2) -> Long.compare(x.at, y2.at));
                save(a, c, redraw);
                CampaignRunner.arm(a, 0);
            }, cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE),
                    android.text.format.DateFormat.is24HourFormat(a)).show();
        }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH));
        d.getDatePicker().setMinDate(System.currentTimeMillis() - 1000);
        d.show();
    }

    /** The words in a roomy box; saved with the rules checked again. */
    static void edit(final Activity a, final Campaign c, final Campaign.Item it, final Runnable redraw) {
        final EditText box = Ui.field(a, "The post", it.text, false, true);
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        box.setMinLines(6);
        box.setMaxLines(14);
        LinearLayout wrap = new LinearLayout(a);
        int p = Ui.dp(a, 20);
        wrap.setPadding(p, Ui.dp(a, 8), p, 0);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(box, new LinearLayout.LayoutParams(-1, -2));
        // how the buyer sees it on this network, as it is typed
        final ai.ibiko.marketing.ProductKit.Network net = ai.ibiko.marketing.ProductKit.network(it.network);
        final TextView preview = Ui.text(a, ai.ibiko.marketing.ProductKit.describe(net, it.text), 13, Ui.SUB, false);
        preview.setTag("post_preview");
        preview.setLineSpacing(0, 1.1f);
        wrap.addView(preview, Ui.wide(a, 8));
        box.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) {
            }

            public void onTextChanged(CharSequence s, int st, int b, int c) {
            }

            public void afterTextChanged(android.text.Editable e) {
                preview.setText(ai.ibiko.marketing.ProductKit.describe(net, e.toString()));
            }
        });
        final int most = "x".equals(it.network) ? 280 : 2200;
        final androidx.appcompat.app.AlertDialog fixing = new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle("Edit the post")
                .setView(wrap)
                .setPositiveButton("Save", (d, w) -> {
                    String t = box.getText().toString().trim();
                    if (t.isEmpty()) {
                        Toast.makeText(a, "A post needs words. To drop it, take it out instead.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (t.length() > most) {
                        Toast.makeText(a, CampaignRunner.shown(it.network) + " takes " + most + " characters; this is "
                                + t.length() + ". It was cut to fit.", Toast.LENGTH_LONG).show();
                        t = t.substring(0, most);
                    }
                    it.text = t;
                    save(a, c, redraw);
                })
                .setNeutralButton("Fix spelling", null)
                .setNegativeButton("Cancel", null)
                .show();
        // the AI corrects spelling and typos only; the dialog stays open to read the result and save it
        final android.content.Context app = a.getApplicationContext();
        fixing.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v -> {
            final String before = box.getText().toString();
            v.setEnabled(false);
            Toast.makeText(a, "Checking the spelling\u2026", Toast.LENGTH_SHORT).show();
            ai.ibiko.Background.job(() -> {
                final String after = ai.ibiko.social.campaign.SpellFix.fix(ai.ibiko.social.campaign.CampaignStudio.brain(app), before);
                a.runOnUiThread(() -> {
                    v.setEnabled(true);
                    if (after.equals(before)) {
                        Toast.makeText(a, "No spelling mistakes found.", Toast.LENGTH_SHORT).show();
                    } else if (box.getText().toString().equals(before)) {
                        box.setText(after);
                        box.setSelection(box.length());
                        Toast.makeText(a, "Spelling fixed. Read it, then Save.", Toast.LENGTH_SHORT).show();
                    }
                });
            }, "ibiko-spell").start();
        });
    }

    static void save(Activity a, Campaign c, Runnable redraw) {
        try {
            CampaignRunner.store(a).put(c);
        } catch (IOException e) {
            Toast.makeText(a, "The change couldn't be saved.", Toast.LENGTH_SHORT).show();
            // drawn as it is saved, not as the change that didn't stick
            Campaign kept = CampaignRunner.store(a).get(c.id);
            if (kept != null) {
                c.items.clear();
                c.items.addAll(kept.items);
            }
        }
        if (redraw != null) {
            redraw.run();
        }
    }

}
