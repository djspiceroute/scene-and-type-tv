package io.github.djspiceroute.sceneandtype;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Scene & Type's settings for the outside world, and the only code in the app that uses the network.
 *
 * Internet and Location are two switches, both off until the TV's owner turns them on in Scene & Type's settings.
 * With Internet off, {@link #refresh} returns before opening any connection: that check is the one gate.
 * With Internet on, the single request the app ever makes is the weather call to Open-Meteo, which carries
 * a latitude and a longitude rounded to two decimals (about a kilometre) and nothing else: no account, no
 * device or profile identifier, nothing about what is installed or played.
 */
final class Weather {
    private static final String PREFS = "lab_settings";
    private static final String KEY_INTERNET = "internet", KEY_LOCATION = "location", KEY_FESTIVALS = "festivals";
    private static final String KEY_PLACE = "place";
    private static final String KEY_TEMP = "weather_temp", KEY_CODE = "weather_code", KEY_AT = "weather_at";
    private static final String KEY_FOR = "weather_for";

    static final long REFRESH_MS = 30 * 60 * 1000L;
    /** A reading older than this is not shown. */
    static final long STALE_MS = 3 * 60 * 60 * 1000L;

    /** The built-in places: name, latitude, longitude. The first is the default. */
    static final String[] PLACES = {
            "Bengaluru", "Mysuru", "Mangaluru", "Hubballi", "Chennai", "Hyderabad", "Kochi", "Thiruvananthapuram",
            "Mumbai", "Pune", "Panaji", "Ahmedabad", "Delhi", "Jaipur", "Chandigarh", "Lucknow", "Kolkata", "Bhopal",
            "Patna", "Guwahati"};
    private static final double[][] COORDS = {
            {12.97, 77.59}, {12.30, 76.64}, {12.91, 74.86}, {15.36, 75.12}, {13.08, 80.27}, {17.39, 78.49},
            {9.93, 76.27}, {8.52, 76.94}, {19.08, 72.88}, {18.52, 73.86}, {15.49, 73.83}, {23.02, 72.57},
            {28.61, 77.21}, {26.91, 75.79}, {30.73, 76.78}, {26.85, 80.95}, {22.57, 88.36}, {23.26, 77.41},
            {25.59, 85.14}, {26.14, 91.74}};

    private static boolean busy;

    private Weather() {
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean internet(Context context) {
        return prefs(context).getBoolean(KEY_INTERNET, false);
    }

    static void setInternet(Context context, boolean on) {
        SharedPreferences.Editor edit = prefs(context).edit().putBoolean(KEY_INTERNET, on);
        // Switching off also forgets the last reading.
        if (!on) edit.remove(KEY_TEMP).remove(KEY_CODE).remove(KEY_AT).remove(KEY_FOR);
        edit.apply();
    }

    /** True only when the switch is on and the system permission is still granted. */
    static boolean location(Context context) {
        return prefs(context).getBoolean(KEY_LOCATION, false)
                && context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static void setLocation(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_LOCATION, on).apply();
    }

    static boolean festivals(Context context) {
        return prefs(context).getBoolean(KEY_FESTIVALS, true);
    }

    static void setFestivals(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_FESTIVALS, on).apply();
    }

    static int place(Context context) {
        return Math.floorMod(prefs(context).getInt(KEY_PLACE, 0), PLACES.length);
    }

    static void setPlace(Context context, int index) {
        prefs(context).edit().putInt(KEY_PLACE, Math.floorMod(index, PLACES.length)).apply();
    }

    /** The TV's last known position when Location is on and the TV has one; otherwise null. Never asks for a new fix. */
    static double[] position(Context context) {
        if (!location(context)) return null;
        try {
            LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location best = null;
            for (String provider : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            return best != null ? new double[] {best.getLatitude(), best.getLongitude()} : null;
        } catch (RuntimeException denied) {
            return null;
        }
    }

    /** The built-in place nearest to a position, when one lies within about 60 km; otherwise null. Worked out on the TV. */
    static String nearest(double[] position) {
        int best = -1;
        double bestKm = 60;
        for (int i = 0; i < COORDS.length; i++) {
            double dLat = (position[0] - COORDS[i][0]) * 111.0;
            double dLon = (position[1] - COORDS[i][1]) * 111.0 * Math.cos(Math.toRadians(position[0]));
            double km = Math.sqrt(dLat * dLat + dLon * dLon);
            if (km < bestKm) {
                bestKm = km;
                best = i;
            }
        }
        return best >= 0 ? PLACES[best] : null;
    }

    /** The Wi-Fi network's name, which Android gives only to apps allowed the TV's location; otherwise null. */
    static String wifiName(Context context) {
        if (!location(context)
                || context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        try {
            WifiManager wm = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            WifiInfo info = wm != null ? wm.getConnectionInfo() : null;
            String ssid = info != null ? info.getSSID() : null;
            if (ssid == null || ssid.isEmpty() || ssid.contains("unknown ssid")) return null;
            return ssid.startsWith("\"") && ssid.endsWith("\"") && ssid.length() > 1 ? ssid.substring(1, ssid.length() - 1) : ssid;
        } catch (RuntimeException denied) {
            return null;
        }
    }

    /** "24° CLEAR", or null when Internet is off or there is no recent reading. */
    static String line(Context context) {
        if (!internet(context)) return null;
        SharedPreferences p = prefs(context);
        long at = p.getLong(KEY_AT, 0), now = System.currentTimeMillis();
        if (at <= 0 || at > now || now - at > STALE_MS) return null;
        return Math.round(p.getFloat(KEY_TEMP, 0)) + "\u00B0 " + word(p.getInt(KEY_CODE, -1));
    }

    private static String word(int code) {
        if (code == 0 || code == 1) return "CLEAR";
        if (code == 2) return "PARTLY CLOUDY";
        if (code == 3) return "CLOUDY";
        if (code == 45 || code == 48) return "FOG";
        if (code >= 51 && code <= 57) return "DRIZZLE";
        if (code >= 61 && code <= 67) return "RAIN";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "SNOW";
        if (code >= 80 && code <= 82) return "SHOWERS";
        if (code >= 95) return "STORM";
        return "";
    }

    /**
     * Fetches the weather when Internet is on and the last reading is older than half an hour (or was for
     * another place). Called only while the home screen is showing. done runs on the calling thread's
     * looper owner via the given poster when a new reading has been stored.
     */
    static void refresh(final Context context, final Runnable done) {
        // The gate: with Internet off nothing below runs, so the app opens no connection at all.
        if (!internet(context)) return;
        double[] here = position(context);
        if (here == null) here = COORDS[place(context)];
        final String lat = String.format(Locale.US, "%.2f", here[0]), lon = String.format(Locale.US, "%.2f", here[1]);
        final String where = lat + "," + lon;
        SharedPreferences p = prefs(context);
        long at = p.getLong(KEY_AT, 0), now = System.currentTimeMillis();
        boolean fresh = at > 0 && at <= now && now - at < REFRESH_MS && where.equals(p.getString(KEY_FOR, ""));
        synchronized (Weather.class) {
            if (fresh || busy) return;
            busy = true;
        }
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("https://api.open-meteo.com/v1/forecast?latitude=" + lat
                        + "&longitude=" + lon + "&current=temperature_2m,weather_code").openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                // A plain name in place of Android's default, which carries the TV's model and build.
                c.setRequestProperty("User-Agent", "Home2");
                if (c.getResponseCode() == 200) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    try (InputStream in = c.getInputStream()) {
                        byte[] buffer = new byte[4096];
                        int n;
                        while ((n = in.read(buffer)) > 0 && out.size() < 64 * 1024) out.write(buffer, 0, n);
                    }
                    JSONObject current = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8))
                            .getJSONObject("current");
                    // Internet may have been switched off while the request was in the air.
                    if (internet(context)) {
                        prefs(context).edit().putFloat(KEY_TEMP, (float) current.getDouble("temperature_2m"))
                                .putInt(KEY_CODE, current.optInt("weather_code", -1))
                                .putLong(KEY_AT, System.currentTimeMillis()).putString(KEY_FOR, where).apply();
                        done.run();
                    }
                }
            } catch (Exception offline) {
                // No network or an odd answer: the last reading stays until it is three hours old.
            } finally {
                if (c != null) c.disconnect();
                synchronized (Weather.class) {
                    busy = false;
                }
            }
        }, "weather").start();
    }
}
