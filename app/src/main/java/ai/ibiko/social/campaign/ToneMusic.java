package ai.ibiko.social.campaign;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Plays a {@link ToneSong} on the phone: Tone.js renders it offline in a hidden web view, faster than real time. */
public final class ToneMusic {
    private ToneMusic() {
    }

    /** The song's sound for {@code seconds}, 44.1 kHz stereo interleaved; null when it couldn't be played. */
    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    public static short[] render(Context context, String song, double seconds) {
        if (song == null || song.isEmpty() || !ToneSong.playable(ai.ibiko.brain.MiniJson.parse(song))
                || Looper.myLooper() == Looper.getMainLooper()) {
            return null;
        }
        final Context app = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final CountDownLatch done = new CountDownLatch(1);
        final ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        final boolean[] ok = {false};
        final WebView[] holder = {null};
        final String page = ToneSong.page(song, seconds);
        main.post(() -> {
            try {
                WebView w = new WebView(app);
                holder[0] = w;
                WebSettings s = w.getSettings();
                s.setJavaScriptEnabled(true);
                s.setAllowFileAccess(false);
                s.setAllowContentAccess(false);
                s.setMediaPlaybackRequiresUserGesture(false);
                w.addJavascriptInterface(new Object() {
                    @JavascriptInterface
                    public void piece(String b64) {
                        byte[] b = Base64.decode(b64, Base64.DEFAULT);
                        synchronized (pcm) {
                            pcm.write(b, 0, b.length);
                        }
                    }

                    @JavascriptInterface
                    public void done() {
                        ok[0] = true;
                        done.countDown();
                    }

                    @JavascriptInterface
                    public void fail(String why) {
                        done.countDown();
                    }
                }, "IbikoSound");
                w.setWebViewClient(new WebViewClient() {
                    @Override
                    public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                        WebResourceResponse bundled = CampaignImage.bundled(app, request);
                        if (bundled != null || "about".equals(request.getUrl().getScheme())) {
                            return bundled; // only the bundled library: the song page reaches nothing else
                        }
                        return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", null,
                                new java.io.ByteArrayInputStream(new byte[0]));
                    }
                });
                w.loadDataWithBaseURL("https://ibiko.local/", page, "text/html", "utf-8", null);
            } catch (RuntimeException e) {
                done.countDown();
            }
        });
        try {
            done.await((long) (seconds * 3 + 20), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        main.post(() -> {
            if (holder[0] != null) {
                holder[0].destroy();
            }
        });
        if (!ok[0]) {
            return null;
        }
        byte[] b;
        synchronized (pcm) {
            b = pcm.toByteArray();
        }
        int frames = b.length / 4;
        if (frames < ClipMusic.RATE / 2) {
            return null;
        }
        double[] l = new double[frames], r = new double[frames];
        double peak = 0;
        for (int i = 0; i < frames; i++) {
            l[i] = (short) ((b[i * 4] & 255) | (b[i * 4 + 1] << 8)) / 32768.0;
            r[i] = (short) ((b[i * 4 + 2] & 255) | (b[i * 4 + 3] << 8)) / 32768.0;
            peak = Math.max(peak, Math.max(Math.abs(l[i]), Math.abs(r[i])));
        }
        return peak < 0.003 ? null : ClipMusic.finish(l, r); // silence is no song
    }
}
