package ai.ibiko.marketing;

import android.content.Context;

import java.io.File;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Catalog;
import ai.ibiko.social.campaign.CampaignRunner;

/**
 * Where a business's records live. The owner's own businesses share the app's files as before; a client's business
 * (one the owner runs for a fee) has a folder of its own, so its customers, deals and sales never mix with the owner's
 * or another client's.
 */
public final class Workspace {
    private Workspace() {
    }

    /** The file for {@code path} (relative to the app's files) in the business now in use. */
    public static File file(Context c, String path) {
        Brand now;
        try {
            now = CampaignRunner.brands(c).current();
        } catch (RuntimeException e) {
            now = null;
        }
        return file(c, now, path);
    }

    /** The business a record belongs to: the one with {@code brandId}, else (for older records) the one in use. */
    public static Brand brand(Context c, String brandId) {
        try {
            Brand b = brandId == null || brandId.isEmpty() ? null : CampaignRunner.brands(c).get(brandId);
            return b != null ? b : CampaignRunner.brands(c).current();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The distinct folders of every workspace for {@code path}: the owner's, then each client's. */
    public static java.util.List<File> every(Context c, String path) {
        java.util.List<File> out = new java.util.ArrayList<File>();
        out.add(new File(c.getFilesDir(), path));
        try {
            for (Brand b : CampaignRunner.brands(c).all()) {
                File f = file(c, b, path);
                if (!out.contains(f)) {
                    out.add(f);
                }
            }
        } catch (RuntimeException ignored) {
            // the owner's alone
        }
        return out;
    }

    /** The file for {@code path} in a given business's workspace. */
    public static File file(Context c, Brand b, String path) {
        return file(c.getFilesDir(), b, path);
    }

    /** As {@link #file(Context, Brand, String)}, from the app's files folder. */
    public static File file(File files, Brand b, String path) {
        if (b == null || !b.client || b.id.isEmpty()) {
            return new File(files, path);
        }
        return new File(new File(new File(files, "clients"), Catalog.safe(b.id)), new File(path).getName());
    }
}
