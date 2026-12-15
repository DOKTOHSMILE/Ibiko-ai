package ai.ibiko.chat.ui;

import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;

/** Picking photos from the phone's gallery (the photo picker), one or several at once. */
public final class Gallery {
    private Gallery() {
    }

    /** The gallery, letting the person pick up to {@code most} photos (1: a single photo). */
    public static Intent photos(int most) {
        Intent pick = new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*");
        int cap = Math.min(most, MediaStore.getPickImagesMaxLimit());
        if (cap > 1) {
            pick.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, cap);
        }
        return pick;
    }

    /** Where there's no photo picker: the files app, several photos allowed. */
    public static Intent files(int most) {
        return new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, most > 1);
    }

    /** Opens the gallery for {@code request}, or the files app when the phone has no photo picker. */
    public static boolean open(android.app.Activity a, int request, int most) {
        try {
            a.startActivityForResult(photos(most), request);
            return true;
        } catch (android.content.ActivityNotFoundException e) {
            try {
                a.startActivityForResult(files(most), request);
                return true;
            } catch (android.content.ActivityNotFoundException none) {
                android.widget.Toast.makeText(a, "No gallery to pick photos from.", android.widget.Toast.LENGTH_SHORT).show();
                return false;
            }
        }
    }

    /** The photos picked, in the order chosen. */
    public static List<Uri> picked(Intent data) {
        List<Uri> out = new ArrayList<Uri>();
        if (data == null) {
            return out;
        }
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                Uri u = data.getClipData().getItemAt(i).getUri();
                if (u != null) {
                    out.add(u);
                }
            }
        } else if (data.getData() != null) {
            out.add(data.getData());
        }
        return out;
    }
}
