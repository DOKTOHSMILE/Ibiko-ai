package ai.ibiko.marketing;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Opens one public page in a hidden browser, as the owner's phone would (no account, images off to save data), and
 * runs a reader on it. A page behind a "Just a moment" check is given time to pass it. Call off the main thread.
 */
public final class PageReader {
    private PageReader() {
    }

    /** What the reader returned, or null when the page didn't load in time. */
    public static String read(Context c, String url, String reader, long timeoutMs) {
        return read(c, url, reader, timeoutMs, null);
    }

    /** As {@link #read(Context, String, String, long)}, as the given browser ({@code userAgent}; null for the phone's own). */
    public static String read(Context c, String url, String reader, long timeoutMs, final String userAgent) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return null;
        }
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final CountDownLatch done = new CountDownLatch(1);
        final String[] result = {null};
        final WebView[] holder = new WebView[1];
        final long until = System.currentTimeMillis() + timeoutMs;
        main.post(() -> {
            try {
                WebView w = new WebView(app);
                holder[0] = w;
                WebSettings s = w.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setAllowFileAccess(false);
                s.setBlockNetworkImage(true);
                s.setLoadsImagesAutomatically(false);
                if (userAgent != null) {
                    s.setUserAgentString(userAgent);
                }
                w.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(2400, android.view.View.MeasureSpec.EXACTLY));
                w.layout(0, 0, 1080, 2400);
                w.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onPageFinished(WebView view, String loaded) {
                        main.postDelayed(() -> look(view), 1500); // listings often arrive just after the page
                    }

                    private void look(WebView view) {
                        if (done.getCount() == 0) {
                            return;
                        }
                        view.evaluateJavascript(reader, v -> {
                            if (MarketWatch.waiting(v) || !MarketWatch.read(v)) {
                                if (System.currentTimeMillis() + 2000 < until) {
                                    main.postDelayed(() -> look(view), 2000); // the check is still running: wait
                                }
                                return;
                            }
                            result[0] = v;
                            done.countDown();
                        });
                    }
                });
                w.loadUrl(url);
            } catch (RuntimeException e) {
                done.countDown(); // no browser on this phone (or a test): nothing read
            }
        });
        try {
            done.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        main.post(() -> {
            if (holder[0] != null) {
                holder[0].stopLoading();
                holder[0].destroy();
            }
        });
        return result[0];
    }
}
