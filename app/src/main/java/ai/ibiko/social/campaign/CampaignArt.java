package ai.ibiko.social.campaign;

import android.content.Context;
import java.io.File;
import java.io.IOException;

/**
 * The campaign's main photograph, made once by the picture model (when one is set up) and kept for every poster, so
 * the campaign looks like one piece. The photo carries no words: the poster sets them ({@link AdPoster}).
 */
public final class CampaignArt {
    private CampaignArt() {
    }

    /** What the picture model is asked for: a commercial photo for the trade, with room for the words, no text. */
    static String prompt(Campaign.Brief b) {
        AdPoster.Trade t = AdPoster.trade(b);
        String scene;
        switch (t.name) {
            case "property":
                scene = "well-kept green plots of land with white survey pegs, a paved estate road and modern houses in the"
                        + " distance under a bright blue sky, a happy couple of buyers looking over the land on the right";
                break;
            case "food":
                scene = "the food beautifully plated on a warm table, close-up, appetising, steam and fresh ingredients";
                break;
            case "tech":
                scene = "the product on a clean modern desk with soft blue light, a person using it";
                break;
            case "fashion":
            case "beauty":
                scene = "a confident model wearing or using the product, editorial studio lighting";
                break;
            case "events":
                scene = "an energetic crowd at a well-lit evening event, stage lights and confetti";
                break;
            case "travel":
                scene = "a beautiful destination at golden hour, a happy traveller with luggage";
                break;
            case "finance":
                scene = "a confident professional reviewing growth on a phone in a modern office";
                break;
            case "farm":
                scene = "a thriving farm with healthy produce in sunlight, a proud farmer";
                break;
            case "services":
                scene = "a friendly professional doing the job carefully for a satisfied customer";
                break;
            case "health":
                scene = "a caring health professional with a smiling patient in a bright clean room";
                break;
            case "education":
                scene = "focused, happy students learning together in a bright classroom";
                break;
            case "auto":
                scene = "a gleaming car in a clean modern workshop or showroom";
                break;
            default:
                scene = "a happy customer enjoying what the business offers, in a real setting";
        }
        String what = b.offer.isEmpty() ? b.business : b.offer;
        return "Photorealistic commercial advertising photograph for: " + what + ". " + scene + "."
                + (b.audience.isEmpty() ? "" : " People like the audience: " + b.audience + ".")
                + " Natural light, realistic proportions and shadows, professional colour grading, the main subject on the"
                + " right half, calm open space on the left for text. No text, no letters, no numbers, no logos, no watermark.";
    }

    /** Shots taken in turn, so a campaign's posts show different views of the same thing. */
    static final String[] SHOTS = {"a wide establishing shot", "a close-up of the detail that matters to a buyer",
            "people in the scene, using or looking at it", "seen from above", "in warm golden-hour light", "a calm eye-level view"};

    /** The picture model's brief for one post: the campaign's photo, aimed at this post's subject and shot. */
    static String prompt(Campaign.Brief b, Campaign.Item it) {
        String about = ((it.theme == null ? "" : it.theme.trim()) + (it.headline == null || it.headline.trim().isEmpty() ? ""
                : ": " + it.headline.trim())).trim();
        String shot = SHOTS[(int) Math.floorMod(it.seed == 0 ? (long) it.id.hashCode() : it.seed, (long) SHOTS.length)];
        return prompt(b) + (about.isEmpty() ? "" : " This photo is for a post about " + about + ": show that, not words about it.")
                + " Make it " + shot + ".";
    }

    /**
     * The post's own photo, made once by the picture model for what this post is about (kept, so it is the same each
     * time it is drawn); the campaign's photo when it can't be made. Null with no picture model. Off the main thread.
     */
    public static File heroFor(Context c, Campaign camp, Campaign.Item it) {
        File dir = new File(new File(c.getFilesDir(), "campaigns"), CampaignRunner.safe(camp.id));
        File kept = new File(dir, "hero-" + CampaignRunner.safe(it.id) + ".jpg");
        if (kept.isFile() && kept.length() > 0) {
            return kept;
        }
        File tried = new File(dir, "hero.tried");
        if (tried.isFile() && System.currentTimeMillis() - tried.lastModified() < 6 * 3_600_000L) {
            return null; // the picture model failed lately: the drawn scene stands
        }
        java.util.List<ai.ibiko.llm.ImageMaker.Source> sources = ai.ibiko.llm.ImageMaker.sources(new ai.ibiko.llm.ProviderStore(c),
                c.getSharedPreferences("ibiko", Context.MODE_PRIVATE).getString("image_model", ""));
        if (sources.isEmpty()) {
            return null;
        }
        dir.mkdirs();
        LiveMaking.stage("The AI picture model is drawing a photo for this post");
        ai.ibiko.llm.ImageMaker.Result r = ai.ibiko.llm.ImageMaker.make(sources, prompt(camp.brief, it), dir, ai.ibiko.llm.ImageMaker.WEB);
        if (r.file != null && r.file.isFile() && r.file.renameTo(kept)) {
            return kept;
        }
        return hero(c, camp); // this one couldn't be made: the campaign's photo (tried once, then the drawn scene)
    }

    /** The photo's file once made (made now when an image model is set up), or null. Off the main thread. */
    public static File hero(Context c, Campaign camp) {
        File dir = new File(new File(c.getFilesDir(), "campaigns"), CampaignRunner.safe(camp.id));
        File kept = new File(dir, "hero.jpg");
        if (kept.isFile() && kept.length() > 0) {
            return kept;
        }
        File tried = new File(dir, "hero.tried");
        if (tried.isFile() && System.currentTimeMillis() - tried.lastModified() < 6 * 3_600_000L) {
            return null; // it failed lately: the drawn scene stands, without asking again for every post
        }
        java.util.List<ai.ibiko.llm.ImageMaker.Source> sources = ai.ibiko.llm.ImageMaker.sources(new ai.ibiko.llm.ProviderStore(c),
                c.getSharedPreferences("ibiko", Context.MODE_PRIVATE).getString("image_model", ""));
        if (sources.isEmpty()) {
            return null;
        }
        dir.mkdirs();
        ai.ibiko.llm.ImageMaker.Result r = ai.ibiko.llm.ImageMaker.make(sources, prompt(camp.brief), dir, ai.ibiko.llm.ImageMaker.WEB);
        if (r.file != null && r.file.isFile() && r.file.renameTo(kept)) {
            return kept;
        }
        try {
            new java.io.FileOutputStream(tried).close();
        } catch (java.io.IOException ignored) {
            // asked again next time
        }
        return null;
    }

    /** The photo for a tile: one benefit the business states, shown as a scene ("Good road access": a paved road). */
    static String tilePrompt(Campaign.Brief b, String benefit) {
        String what = b.offer.isEmpty() ? b.business : b.offer;
        return "Photorealistic commercial photograph showing \"" + benefit + "\" for: " + what + ". A clear, attractive"
                + " real-world scene, natural light, professional colour grading. No text, no letters, no logos, no watermark.";
    }

    /** Up to {@code most} tiles: a photo for each of the first benefits, made once and kept; none without a picture model. */
    public static java.util.List<String[]> tiles(Context c, Campaign camp, int most) {
        java.util.List<String[]> out = new java.util.ArrayList<String[]>();
        File dir = new File(new File(c.getFilesDir(), "campaigns"), CampaignRunner.safe(camp.id));
        java.util.List<ai.ibiko.llm.ImageMaker.Source> sources = null;
        for (String benefit : AdPoster.benefits(camp.brief, 5)) {
            if (out.size() >= most) {
                break;
            }
            File kept = new File(dir, "tile-" + Integer.toHexString(benefit.toLowerCase(java.util.Locale.ROOT).hashCode()) + ".jpg");
            if (!kept.isFile()) {
                File tried = new File(dir, kept.getName() + ".tried");
                if (tried.isFile() && System.currentTimeMillis() - tried.lastModified() < 6 * 3_600_000L) {
                    continue;
                }
                if (sources == null) {
                    sources = ai.ibiko.llm.ImageMaker.sources(new ai.ibiko.llm.ProviderStore(c),
                            c.getSharedPreferences("ibiko", Context.MODE_PRIVATE).getString("image_model", ""));
                }
                if (sources.isEmpty()) {
                    return out;
                }
                dir.mkdirs();
                ai.ibiko.llm.ImageMaker.Result r = ai.ibiko.llm.ImageMaker.make(sources, tilePrompt(camp.brief, benefit), dir, ai.ibiko.llm.ImageMaker.WEB);
                if (r.file == null || !r.file.renameTo(kept)) {
                    try {
                        new java.io.FileOutputStream(tried).close();
                    } catch (java.io.IOException ignored) {
                        // asked again next time
                    }
                    continue;
                }
            }
            out.add(new String[] {ART + kept.getName(), benefit});
        }
        return out;
    }

    /**
     * The post's product photo with its background taken away by the picture model, made once and kept (so each
     * product photo costs one picture). Null when there is no photo, no OpenAI image model, or the model left the
     * background in. Off the main thread.
     */
    static File cutoutFor(Context c, Campaign camp, Campaign.Item it) {
        String id = Catalog.photoOf(camp, it);
        if (!id.startsWith(Catalog.PHOTO) || id.length() <= Catalog.PHOTO.length()) {
            return null;
        }
        id = id.substring(Catalog.PHOTO.length());
        File dir = new File(new File(c.getFilesDir(), "campaigns"), CampaignRunner.safe(camp.id));
        File kept = new File(dir, "cut-" + id + ".png");
        if (kept.isFile()) {
            return kept;
        }
        File no = new File(dir, kept.getName() + ".no"), tried = new File(dir, kept.getName() + ".tried");
        if (no.isFile() || tried.isFile() && System.currentTimeMillis() - tried.lastModified() < 6 * 3_600_000L) {
            return null;
        }
        File photo = CampaignRunner.catalog(c, camp).photoFile(id);
        if (!photo.isFile()) {
            return null;
        }
        File busy = new File(dir, kept.getName() + ".busy");
        if (!busy.isFile()) {
            if (cutHere(c, photo, kept)) {
                return kept; // the background taken away on the phone: free, no picture service asked
            }
            mark(busy); // its background isn't plain: not tried on the phone again
        }
        java.util.List<ai.ibiko.llm.ImageMaker.Source> sources = ai.ibiko.llm.ImageMaker.sources(new ai.ibiko.llm.ProviderStore(c),
                c.getSharedPreferences("ibiko", Context.MODE_PRIVATE).getString("image_model", ""));
        boolean any = false;
        for (ai.ibiko.llm.ImageMaker.Source s : sources) {
            any |= ai.ibiko.llm.ImageMaker.cuts(s);
        }
        if (!any) {
            return null;
        }
        dir.mkdirs();
        LiveMaking.stage("Cutting the product out of its photo");
        ai.ibiko.llm.ImageMaker.Result r = ai.ibiko.llm.ImageMaker.cutout(sources, photo, kept, ai.ibiko.llm.ImageMaker.WEB);
        if (r.file == null) {
            mark(tried); // a passing failure: asked again in a few hours
            return null;
        }
        if (!clear(kept)) {
            kept.delete();
            mark(no); // the background stayed: the photo is used as it is from now on
            return null;
        }
        return kept;
    }

    /**
     * Cuts the product out of {@code photo} on the phone into {@code out}: a plain background by its colour
     * ({@link PlainCut}), a busy one by MediaPipe's segmenter ({@link SmartCut}); false when neither can.
     */
    static boolean cutHere(Context c, File photo, File out) {
        LiveMaking.stage("Cutting the product out of its photo");
        android.graphics.Bitmap b = null, cut = null;
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(photo.getPath(), o);
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= 900) {
                sample *= 2;
            }
            android.graphics.BitmapFactory.Options r = new android.graphics.BitmapFactory.Options();
            r.inSampleSize = sample;
            b = android.graphics.BitmapFactory.decodeFile(photo.getPath(), r);
            if (b == null) {
                return false;
            }
            int w = b.getWidth(), h = b.getHeight();
            int[] px = new int[w * h];
            b.getPixels(px, 0, w, 0, 0, w, h);
            PlainCut.Cut done = PlainCut.cut(px, w, h);
            if (done == null && c != null) {
                done = SmartCut.cut(c, b, px);
            }
            if (done == null) {
                return false;
            }
            cut = android.graphics.Bitmap.createBitmap(done.pixels, done.width, done.height, android.graphics.Bitmap.Config.ARGB_8888);
            out.getParentFile().mkdirs();
            File part = new File(out.getPath() + ".part");
            try (java.io.FileOutputStream f = new java.io.FileOutputStream(part)) {
                if (!cut.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, f)) {
                    return false;
                }
            }
            return part.renameTo(out);
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
            return false;
        } finally {
            if (b != null) {
                b.recycle();
            }
            if (cut != null) {
                cut.recycle();
            }
        }
    }

    /** The post's product cut out of its photo when it was made already (never makes one: that may be paid), or null. */
    static File keptCutout(Context c, Campaign camp, Campaign.Item it) {
        String id = Catalog.photoOf(camp, it);
        if (!id.startsWith(Catalog.PHOTO) || id.length() <= Catalog.PHOTO.length()) {
            return null;
        }
        File kept = new File(new File(new File(c.getFilesDir(), "campaigns"), CampaignRunner.safe(camp.id)),
                "cut-" + id.substring(Catalog.PHOTO.length()) + ".png");
        return kept.isFile() && kept.length() > 0 ? kept : null;
    }

    /** The post's own photo when it was made already (never makes one: that may be paid), or null. */
    static File keptHero(Context c, Campaign camp, Campaign.Item it) {
        File kept = new File(new File(new File(c.getFilesDir(), "campaigns"), CampaignRunner.safe(camp.id)),
                "hero-" + CampaignRunner.safe(it.id) + ".jpg");
        return kept.isFile() && kept.length() > 0 ? kept : null;
    }

    /** True when a picture's corners are see-through: its background was taken away. */
    static boolean clear(File png) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = 4;
        android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(png.getPath(), o);
        if (b == null) {
            return false;
        }
        try {
            int w = b.getWidth() - 1, h = b.getHeight() - 1, seeThrough = 0;
            for (int[] p : new int[][]{{0, 0}, {w, 0}, {0, h}, {w, h}}) {
                if (android.graphics.Color.alpha(b.getPixel(p[0], p[1])) < 40) {
                    seeThrough++;
                }
            }
            return seeThrough >= 3;
        } finally {
            b.recycle();
        }
    }

    private static void mark(File f) {
        try {
            new java.io.FileOutputStream(f).close();
        } catch (IOException ignored) {
            // asked again next time
        }
    }

    /** Everything a poster may show for this campaign: the main photo and the tiles (made on first use). */
    public static AdPoster.Art art(Context c, Campaign camp, Campaign.Item it) {
        AdPoster.Art a = new AdPoster.Art();
        if (!it.ownPhoto.isEmpty()) {
            a = CampaignMedia.framedArt(camp, it); // the person's own photos, framed in the banner
        } else if (!it.product.isEmpty()) {
            a.hero = Catalog.photoOf(camp, it); // the real product leads (one of its photos)
            File cut = cutoutFor(c, camp, it);
            if (cut != null) {
                a.cutout = ART + cut.getName(); // the same photo with its background taken away, on the plain ground
            }
        } else {
            File h = heroFor(c, camp, it); // a photo of its own for each post, so no two posts look alike
            a.hero = h == null ? "" : ART + h.getName();
        }
        a.tiles.addAll(tiles(c, camp, 3));
        File logo = logo(c, camp);
        if (logo != null) {
            a.logo = address(logo);
            a.logoPad = logoPad(logo);
        }
        return a;
    }

    /** Where a business's logo is kept: with its saved profile when it has one, else with the campaign. */
    public static File logoFile(Context c, Campaign.Brief b, String campaignId) {
        if (b.brandId != null && !b.brandId.isEmpty()) {
            return new File(new File(c.getFilesDir(), "brands"), CampaignRunner.safe(b.brandId) + "-logo.png");
        }
        return new File(new File(new File(c.getFilesDir(), "campaigns"), CampaignRunner.safe(campaignId == null ? "" : campaignId)), "logo.png");
    }

    /** Where a saved business's own logo is kept (every campaign for it uses this one). */
    public static File brandLogo(Context c, String brandId) {
        return new File(new File(c.getFilesDir(), "brands"), CampaignRunner.safe(brandId) + "-logo.png");
    }

    /** The space around a logo on its white tile, as a percent of the tile on each side (0 to 30; 10 unless set). */
    public static int logoPad(File logo) {
        File f = new File(logo.getPath() + ".pad");
        try {
            if (f.isFile()) {
                int n = Integer.parseInt(new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8).trim());
                return Math.max(0, Math.min(30, n));
            }
        } catch (IOException | RuntimeException ignored) {
            // the default below
        }
        return 10;
    }

    public static void setLogoPad(File logo, int pad) {
        try {
            java.nio.file.Files.write(new File(logo.getPath() + ".pad").toPath(),
                    String.valueOf(Math.max(0, Math.min(30, pad))).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // the logo keeps its old space
        }
    }

    /** Removes a logo and its setting. */
    public static void removeLogo(File logo) {
        logo.delete();
        new File(logo.getPath() + ".pad").delete();
    }

    /** Keeps a picked picture as the logo at {@code out}. */
    public static boolean keepLogoAt(Context c, android.net.Uri picked, File out) {
        return keepLogo(android.graphics.ImageDecoder.createSource(c.getContentResolver(), picked), out);
    }

    /** The business's logo when one was added, else null. */
    public static File logo(Context c, Campaign camp) {
        File f = logoFile(c, camp.brief, camp.id);
        return f.isFile() && f.length() > 0 ? f : null;
    }

    /** Keeps a picked logo (at most 512 on its longest side, as PNG so a clear background stays clear). */
    public static boolean keepLogo(Context c, Campaign.Brief b, String campaignId, android.net.Uri picked) {
        return keepLogo(c, b, campaignId, android.graphics.ImageDecoder.createSource(c.getContentResolver(), picked));
    }

    /** Keeps a picture sent in the campaign's chat as its logo. */
    public static boolean keepLogo(Context c, Campaign.Brief b, String campaignId, File picked) {
        return picked != null && picked.isFile()
                && keepLogo(c, b, campaignId, android.graphics.ImageDecoder.createSource(picked));
    }

    private static boolean keepLogo(Context c, Campaign.Brief b, String campaignId, android.graphics.ImageDecoder.Source src) {
        return keepLogo(src, logoFile(c, b, campaignId));
    }

    private static boolean keepLogo(android.graphics.ImageDecoder.Source src, File out) {
        try {
            android.graphics.Bitmap bmp = android.graphics.ImageDecoder.decodeBitmap(src, (d, info, s) -> {
                int most = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                if (most > 512) {
                    d.setTargetSize(info.getSize().getWidth() * 512 / most, info.getSize().getHeight() * 512 / most);
                }
                d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            out.getParentFile().mkdirs();
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(out)) {
                return bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
            } finally {
                bmp.recycle();
            }
        } catch (java.io.IOException | RuntimeException e) {
            return false;
        }
    }

    /** How a poster names one of the campaign's photos; {@link #inline} puts the photo in when it is drawn. */
    public static final String ART = "ibiko-art:";

    /** The page with each campaign photo it names put in (kept small on disk: photos only when drawn). */
    public static String inline(Context c, Campaign camp, String html) {
        if (html == null || !html.contains(ART)) {
            return html;
        }
        File dir = new File(new File(c.getFilesDir(), "campaigns"), CampaignRunner.safe(camp.id));
        // a campaign photo by its name, or a picture the person added (in its media folder)
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(ART) + "((?:media/)?[\\w-][\\w.-]*)").matcher(html);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            File f = new File(dir, m.group(1));
            String a = f.isFile() ? address(f) : "";
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(a));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** A photo file as an address the poster page can show. */
    static String address(File f) {
        try {
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            return "data:image/" + (f.getName().endsWith(".png") ? "png" : "jpeg") + ";base64," + java.util.Base64.getEncoder().encodeToString(b);
        } catch (java.io.IOException | OutOfMemoryError e) {
            return "";
        }
    }
}
