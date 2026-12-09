package dev.horizon.s9;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Project icons: fetched once, kept small, and never on the UI thread. */
final class Icons {
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(48);

    private Icons() {}

    static void load(final String url, final ImageView view) {
        if (url == null || url.isEmpty()) return;
        view.setTag(url);
        Bitmap cached = CACHE.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        new Thread(() -> {
            Bitmap bitmap = fetch(url);
            if (bitmap == null) return;
            CACHE.put(url, bitmap);
            view.post(() -> {
                if (url.equals(view.getTag())) view.setImageBitmap(bitmap);
            });
        }, "icon").start();
    }

    private static Bitmap fetch(String url) {
        HttpURLConnection c = null;
        try {
            if (!url.startsWith("https://")) return null;
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "horizon-android/0.11");
            try (InputStream in = c.getInputStream()) {
                return BitmapFactory.decodeStream(in);
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
