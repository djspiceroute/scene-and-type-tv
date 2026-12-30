package io.github.djspiceroute.sceneandtype;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Recently played, per profile. One entry per app, newest first, six at most.
 *
 * Two sources write here. Opening an app from this home screen records the app and the time (no permission
 * needed). {@link MediaWatchService}, when the TV's owner has allowed it, adds what was playing: its title
 * and a small picture. Everything stays in this app's private storage; nothing is sent anywhere.
 */
final class Recents {
    static final int MAX = 6;
    /** Artwork is kept no wider than this, so six pictures cost well under a megabyte of memory. */
    static final int ART_WIDTH = 320;
    private static final String KEY = "recents";

    private Recents() {}

    static final class Item {
        String pkg;
        /** What was playing, or empty when only the launch is known. */
        String title = "";
        long time;
    }

    static synchronized List<Item> list(Context context, Profiles.Profile profile) {
        List<Item> items = new ArrayList<>();
        if (profile.guest) return items;
        try {
            JSONArray array = new JSONArray(Profiles.prefs(context, profile).getString(KEY, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                Item item = new Item();
                item.pkg = o.getString("pkg");
                item.title = o.optString("title", "");
                item.time = o.optLong("time", 0);
                items.add(item);
            }
        } catch (JSONException ignored) {
        }
        return items;
    }

    /**
     * Notes that pkg was opened or played just now, for the profile that is active.
     *
     * @param title what is playing, or null when only the launch is known (a title already held is kept)
     * @param art   its picture, or null; scaled down and stored as a small JPEG
     */
    static synchronized void record(Context context, String pkg, String title, Bitmap art) {
        Profiles.Profile profile = Profiles.active(context, Profiles.load(context));
        if (profile.guest || pkg.equals(context.getPackageName())) return;
        // Home screens and the TV's own input viewer are not something one "recently played".
        if (pkg.startsWith("com.gathin.tvhome") || pkg.equals("com.sony.dtv.tvx")
                || pkg.equals("com.google.android.apps.tv.launcherx") || pkg.equals("com.google.android.tvlauncher")) {
            return;
        }
        if (Profiles.set(context, profile, Profiles.KEY_NO_RECENT).contains(pkg)) return;
        List<Item> items = list(context, profile);
        Item item = null;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).pkg.equals(pkg)) {
                item = items.remove(i);
                break;
            }
        }
        if (item == null) {
            item = new Item();
            item.pkg = pkg;
        }
        if (title != null && !title.isEmpty()) {
            if (!title.equals(item.title)) artFile(context, profile, pkg).delete();
            item.title = title;
        }
        item.time = System.currentTimeMillis();
        items.add(0, item);
        while (items.size() > MAX) artFile(context, profile, items.remove(items.size() - 1).pkg).delete();
        save(context, profile, items);
        if (art != null) saveArt(artFile(context, profile, pkg), art);
    }

    static synchronized void forget(Context context, Profiles.Profile profile, String pkg) {
        List<Item> items = list(context, profile);
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).pkg.equals(pkg)) items.remove(i);
        }
        artFile(context, profile, pkg).delete();
        save(context, profile, items);
    }

    static synchronized void clear(Context context, Profiles.Profile profile) {
        for (Item item : list(context, profile)) artFile(context, profile, item.pkg).delete();
        save(context, profile, new ArrayList<>());
    }

    private static void save(Context context, Profiles.Profile profile, List<Item> items) {
        JSONArray array = new JSONArray();
        Set<String> seen = new HashSet<>();
        try {
            for (Item item : items) {
                if (!seen.add(item.pkg)) continue;
                array.put(new JSONObject().put("pkg", item.pkg).put("title", item.title).put("time", item.time));
            }
        } catch (JSONException ignored) {
        }
        SharedPreferences prefs = Profiles.prefs(context, profile);
        prefs.edit().putString(KEY, array.toString()).apply();
    }

    static File artFile(Context context, Profiles.Profile profile, String pkg) {
        File dir = new File(context.getFilesDir(), "art");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, profile.id + "_" + pkg.replaceAll("[^A-Za-z0-9._]", "_") + ".jpg");
    }

    private static void saveArt(File file, Bitmap art) {
        try {
            int w = art.getWidth(), h = art.getHeight();
            if (w <= 0 || h <= 0) return;
            Bitmap small = art;
            if (w > ART_WIDTH) small = Bitmap.createScaledBitmap(art, ART_WIDTH, Math.max(1, h * ART_WIDTH / w), true);
            if (small.getConfig() == Bitmap.Config.HARDWARE) small = small.copy(Bitmap.Config.ARGB_8888, false);
            try (FileOutputStream out = new FileOutputStream(file)) {
                small.compress(Bitmap.CompressFormat.JPEG, 80, out);
            }
            if (small != art) small.recycle();
        } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
