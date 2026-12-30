package io.github.djspiceroute.sceneandtype;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The people who share this TV. Local to this app. A profile's name can be taken from a Google account, but only
 * from the one account its owner picks in the system's own chooser; nothing else about any account is read.
 *
 * Names and colours live in files/profiles.json so they can be changed from a computer (README.md has the
 * commands). The app writes that file when it is missing, and when a profile is renamed, recoloured, added or
 * removed on the TV. Everything a
 * profile collects (app order, hidden apps, wallpaper, recently played) is kept apart, in its own
 * SharedPreferences file, so replacing profiles.json never loses it.
 */
final class Profiles {
    static final String FILE = "profiles.json";
    private static final String MAIN_PREFS = "lab_profiles";
    private static final String KEY_ACTIVE = "active_profile";
    static final String KEY_ORDER = "order";
    static final String KEY_HIDDEN = "hidden";
    static final String KEY_NO_RECENT = "no_recent";

    private Profiles() {}

    static final class Profile {
        String id;
        String name;
        int colour;
        /** A guest keeps no recently played list. */
        boolean guest;
        /** The Google account this profile was linked to in the system's chooser, or null. Kept on this TV only. */
        String account;
        /** Whether somebody typed this name on the TV. */
        boolean typed;

        /** A name worth showing: typed on the TV, or taken from a linked account. */
        boolean named() {
            return typed || account != null;
        }

        String initial() {
            return name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.getDefault());
        }
    }

    private static final String DEFAULTS = "{\n"
            + "  \"profiles\": [\n"
            + "    {\"id\": \"p1\", \"name\": \"Profile 1\", \"colour\": \"#8B5CF6\"},\n"
            + "    {\"id\": \"p2\", \"name\": \"Profile 2\", \"colour\": \"#3B82F6\"},\n"
            + "    {\"id\": \"guest\", \"name\": \"Guest\", \"colour\": \"#8A8F98\", \"guest\": true}\n"
            + "  ]\n"
            + "}\n";

    /** Reads files/profiles.json, writing the three starting profiles there first when the file is missing. */
    static List<Profile> load(Context context) {
        File file = new File(context.getFilesDir(), FILE);
        String json = null;
        if (file.exists()) {
            try (FileInputStream in = new FileInputStream(file)) {
                byte[] data = new byte[(int) Math.min(file.length(), 64 * 1024)];
                int read = in.read(data);
                json = new String(data, 0, Math.max(0, read), StandardCharsets.UTF_8);
            } catch (IOException ignored) {
            }
        } else {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(DEFAULTS.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
            }
        }
        List<Profile> parsed = json != null ? parse(json) : null;
        // A file that does not parse is left as it is, for its author to fix; the starting profiles stand in.
        return parsed != null && !parsed.isEmpty() ? parsed : parse(DEFAULTS);
    }

    private static List<Profile> parse(String json) {
        try {
            JSONArray array = new JSONObject(json).getJSONArray("profiles");
            List<Profile> list = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            for (int i = 0; i < array.length() && list.size() < 6; i++) {
                JSONObject o = array.getJSONObject(i);
                Profile p = new Profile();
                // The id names a preferences file, so it is kept to plain letters and digits.
                p.id = o.optString("id", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "");
                p.name = o.optString("name", "").trim();
                if (p.id.isEmpty() || p.name.isEmpty() || !ids.add(p.id)) continue;
                try {
                    p.colour = Color.parseColor(o.optString("colour", o.optString("color", "#8A8F98")));
                } catch (IllegalArgumentException e) {
                    p.colour = 0xFF8A8F98;
                }
                p.guest = o.optBoolean("guest", false);
                p.account = o.has("account") ? o.optString("account", null) : null;
                p.typed = o.optBoolean("typed", false);
                list.add(p);
            }
            return list;
        } catch (JSONException e) {
            return null;
        }
    }

    static final int MAX = 6;
    static final int[] COLOURS = {0xFF8B5CF6, 0xFF3B82F6, 0xFF14B8A6, 0xFF22C55E, 0xFFF59E0B, 0xFFEF4444, 0xFFEC4899, 0xFF8A8F98};

    /** Writes the list back to files/profiles.json. */
    static void save(Context context, List<Profile> profiles) {
        try {
            JSONArray array = new JSONArray();
            for (Profile p : profiles) {
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("colour", String.format(Locale.ROOT, "#%06X", p.colour & 0xFFFFFF));
                if (p.guest) o.put("guest", true);
                if (p.account != null) o.put("account", p.account);
                if (p.typed) o.put("typed", true);
                array.put(o);
            }
            String json = new JSONObject().put("profiles", array).toString(2) + "\n";
            try (FileOutputStream out = new FileOutputStream(new File(context.getFilesDir(), FILE))) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
            }
        } catch (JSONException | IOException ignored) {
        }
    }

    /** A new profile at the end of the list, with the first colour nobody has yet. Null when the list is full. */
    static Profile add(Context context, List<Profile> profiles) {
        if (profiles.size() >= MAX) return null;
        Profile p = new Profile();
        p.id = "p" + Long.toString(System.currentTimeMillis(), 36);
        p.name = "Profile " + (profiles.size() + 1);
        p.colour = COLOURS[0];
        for (int colour : COLOURS) {
            boolean taken = false;
            for (Profile other : profiles) taken |= other.colour == colour;
            if (!taken) {
                p.colour = colour;
                break;
            }
        }
        profiles.add(p);
        save(context, profiles);
        return p;
    }

    /** Takes the profile off the list and forgets what it collected. The last one cannot be removed. */
    static boolean remove(Context context, List<Profile> profiles, Profile profile) {
        if (profiles.size() <= 1 || !profiles.remove(profile)) return false;
        // Its recently played pictures are files of their own: they go too.
        Recents.clear(context, profile);
        prefs(context, profile).edit().clear().apply();
        save(context, profiles);
        return true;
    }

    /**
     * A display name from an account name: only the part before the @, with dots, underscores and digits at the
     * ends dropped and the first letter of each word capital. "priya.sharma92@example.com" gives "Priya Sharma".
     * The address itself is never shown.
     */
    static String nameFrom(String account) {
        String local = account == null ? "" : account.split("@")[0];
        local = local.replaceAll("[._+-]+", " ").replaceAll("^[0-9 ]+|[0-9 ]+$", "").trim();
        StringBuilder out = new StringBuilder();
        for (String word : local.split(" +")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(word.substring(0, 1).toUpperCase(Locale.getDefault())).append(word.substring(1));
        }
        return out.length() > 18 ? out.substring(0, 18).trim() : out.toString();
    }

    /**
     * The profiles the home screen works with: the ones linked to a Google account, or, while none is linked,
     * only the one in use, so everything it has collected stays.
     */
    static List<Profile> shown(Context context, List<Profile> all) {
        List<Profile> linked = new ArrayList<>();
        for (Profile p : all) if (p.account != null) linked.add(p);
        if (!linked.isEmpty()) return linked;
        List<Profile> one = new ArrayList<>();
        one.add(active(context, all));
        return one;
    }

    /**
     * Links the account picked in the system's chooser. The first link names the profile in use, which keeps its
     * app order, hidden apps, wallpaper and recently played, and the made-up profiles beside it go. Later links
     * add a profile each. Returns the profile now linked to the account, or null when the list is full.
     */
    static Profile link(Context context, List<Profile> shown, Profile current, String account) {
        for (Profile p : shown) if (account.equalsIgnoreCase(p.account)) return p;
        String name = nameFrom(account);
        if (name.isEmpty()) name = "Profile";
        if (current.account == null) {
            for (Profile other : load(context)) {
                if (other.id.equals(current.id)) continue;
                Recents.clear(context, other);
                prefs(context, other).edit().clear().apply();
            }
            current.account = account;
            current.name = name;
            current.guest = false;
            shown.clear();
            shown.add(current);
            save(context, shown);
            return current;
        }
        Profile made = add(context, shown);
        if (made == null) return null;
        made.account = account;
        made.name = name;
        save(context, shown);
        return made;
    }

    /** Unlinks. The last linked profile stays as the single profile with all it collected; others are removed. */
    static void unlink(Context context, List<Profile> shown, Profile target) {
        if (shown.size() <= 1) {
            target.account = null;
            save(context, shown);
        } else {
            remove(context, shown, target);
        }
    }

    static Profile active(Context context, List<Profile> profiles) {
        String id = context.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE).getString(KEY_ACTIVE, "");
        for (Profile p : profiles) {
            if (p.id.equals(id)) return p;
        }
        return profiles.get(0);
    }

    static void setActive(Context context, Profile profile) {
        context.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ACTIVE, profile.id).apply();
    }

    /** What this profile has collected: app order, hidden apps, wallpaper, recently played. */
    static SharedPreferences prefs(Context context, Profile profile) {
        return context.getSharedPreferences("profile_" + profile.id, Context.MODE_PRIVATE);
    }

    /** The apps this profile keeps first, in order. Apps not named follow alphabetically. */
    static List<String> order(Context context, Profile profile, List<String> starting) {
        String stored = prefs(context, profile).getString(KEY_ORDER, null);
        if (stored == null) return new ArrayList<>(profile.guest ? starting.subList(0, Math.min(2, starting.size())) : starting);
        return new ArrayList<>(Arrays.asList(stored.isEmpty() ? new String[0] : stored.split("\n")));
    }

    static void setOrder(Context context, Profile profile, List<String> order) {
        prefs(context, profile).edit().putString(KEY_ORDER, String.join("\n", order)).apply();
    }

    static Set<String> set(Context context, Profile profile, String key) {
        return new HashSet<>(prefs(context, profile).getStringSet(key, new HashSet<>()));
    }

    /** Adds the package to the set, or takes it out when it is there. Returns whether it is in the set now. */
    static boolean toggle(Context context, Profile profile, String key, String pkg) {
        Set<String> set = set(context, profile, key);
        boolean added = set.add(pkg);
        if (!added) set.remove(pkg);
        prefs(context, profile).edit().putStringSet(key, set).apply();
        return added;
    }
}
