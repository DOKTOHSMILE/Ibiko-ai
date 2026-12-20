package ai.ibiko.chat.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;

import ai.ibiko.R;

/**
 * A picture from this chat, full screen: it opens fitted to the screen; pinch to zoom, drag to move, double-tap to
 * zoom in or back. A big photo is decoded at about the screen's size, so it opens quickly and never runs out of memory.
 */
public final class ImageViewActivity extends AppCompatActivity {
    public static final String EXTRA_PATH = "path";

    ZoomImageView image;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        // the frame (the picture, Close in the corner) is res/layout/screen_image.xml
        Screen s = Screen.of(this, R.layout.screen_image);
        FrameLayout root = (FrameLayout) s.root;
        root.setBackgroundColor(0xFF000000); // a picture is shown on black, in light and dark
        image = s.find(R.id.image_view);
        ImageButton close = s.find(R.id.image_close);
        close.setColorFilter(0xFFFFFFFF); // white on the black backdrop
        close.setOnClickListener(v -> finish());
        TextView save = s.find(R.id.image_save);
        setContentView(root);
        Ui.fitInsets(((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0)); // below the status bar, above the navigation bar

        String path = getIntent().getStringExtra(EXTRA_PATH);
        File file = new File(path == null ? "" : path);
        if (!file.isFile()) {
            save.setVisibility(View.GONE);
        } else {
            save.setOnClickListener(v -> {
                boolean ok = PostShareActivity.toGallery(this, file);
                Toast.makeText(this, ok ? "Saved to Pictures \u203A Ibiko." : "Couldn't save it.", Toast.LENGTH_LONG).show();
            });
        }
        Bitmap bitmap = decode(path == null ? "" : path, Math.max(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels) * 2);
        if (bitmap != null) {
            image.setImageBitmap(bitmap);
        } else {
            TextView gone = Ui.text(this, "This picture isn't on the device any more.", 16, 0xFFFFFFFF, false);
            gone.setGravity(Gravity.CENTER);
            root.addView(gone, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
    }

    /** The picture at no more than about {@code most} pixels on its long side (null when it can't be read). */
    public static Bitmap decode(String path, int most) {
        File f = new File(path);
        if (!f.isFile()) {
            return null;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
        int side = Math.max(bounds.outWidth, bounds.outHeight), sample = 1;
        while (side / (sample * 2) >= Math.max(1, most)) {
            sample *= 2;
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            o.inSampleSize = sample * 4;
            try {
                return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            } catch (OutOfMemoryError again) {
                return null; // shown as a picture that can't be opened, not a crash
            }
        }
    }
}
