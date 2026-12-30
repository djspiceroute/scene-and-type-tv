package io.github.djspiceroute.sceneandtype;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;

/**
 * Work done ahead of the home screen while the TV is still starting. After a restart the TV spends a few
 * seconds unlocking its storage, and the home screen cannot open until it has. The Home button helper is
 * already running by then, so it uses the wait: it reads the wallpaper that was last on show and the fonts,
 * and the home screen takes them ready-made instead of reading them itself.
 *
 * Which wallpaper that was is kept as its file's name in the small store that can be read before unlock. Only
 * that name is kept there.
 */
final class Warm {
    private static final String PREFS = "warm", KEY = "wallpaper";
    private static final String[] WEIGHTS = {"Light", "Regular", "Medium", "SemiBold"};

    private static Bitmap bitmap;
    private static Tone tone;
    private static int ready;

    private Warm() {
    }

    /** The wallpaper now on show, noted for the next start. */
    static void note(Context context, int id) {
        try {
            String name = context.getResources().getResourceEntryName(id);
            context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY, name).apply();
        } catch (RuntimeException ignored) {
        }
    }

    /** Reads the noted wallpaper and the fonts on a thread of its own. Never fails loudly: it is only a head start. */
    static void start(final Context context) {
        Thread thread = new Thread(() -> {
            try {
                Context app = context.getApplicationContext();
                Resources res = app.getResources();
                String name = app.createDeviceProtectedStorageContext()
                        .getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null);
                int id = name == null ? 0 : res.getIdentifier(name, "drawable", app.getPackageName());
                if (id != 0) {
                    DisplayMetrics dm = res.getDisplayMetrics();
                    Bitmap read = decode(res, id, dm.widthPixels, dm.heightPixels);
                    Tone measured = Tone.of(res, id);
                    if (read != null) {
                        synchronized (Warm.class) {
                            bitmap = read;
                            tone = measured;
                            ready = id;
                        }
                        // Not wanted after all (the home screen stepped aside, say): let the picture go.
                        new Handler(Looper.getMainLooper()).postDelayed(() -> {
                            Object[] left = take(ready);
                            if (left != null) ((Bitmap) left[0]).recycle();
                        }, 60_000);
                    }
                }
                for (int font : new int[] {R.font.outfit_thin, R.font.outfit_light, R.font.outfit_regular,
                        R.font.outfit_extralight}) {
                    res.getFont(font);
                }
                for (String weight : WEIGHTS) {
                    Typeface.createFromAsset(app.getAssets(), "fonts/BarlowCondensed-" + weight + ".ttf");
                }
                Class.forName(MainActivity.class.getName());
            } catch (Throwable ignored) {
            }
        }, "warm");
        thread.setDaemon(true);
        thread.start();
    }

    /** The picture read ahead, with what it asks of the text over it, if it is this one; it is handed over once. */
    static synchronized Object[] take(int id) {
        if (bitmap == null || id != ready) return null;
        Object[] out = {bitmap, tone};
        bitmap = null;
        tone = null;
        ready = 0;
        return out;
    }

    /** A picture at the smallest size that still fills a screen of this width and height. */
    static Bitmap decode(Resources res, int id, int width, int height) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeResource(res, id, bounds);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        options.inSampleSize = 1;
        while (bounds.outWidth / (options.inSampleSize * 2) >= width
                && bounds.outHeight / (options.inSampleSize * 2) >= height) {
            options.inSampleSize *= 2;
        }
        options.inPreferredConfig = Bitmap.Config.HARDWARE;
        try {
            return BitmapFactory.decodeResource(res, id, options);
        } catch (RuntimeException | OutOfMemoryError e) {
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            try {
                return BitmapFactory.decodeResource(res, id, options);
            } catch (RuntimeException | OutOfMemoryError e2) {
                return null;
            }
        }
    }
}
