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
 * With Internet on the app makes two kinds of request, both to Open-Meteo. The weather call carries a latitude
 * and a longitude rounded to two decimals (about a kilometre). The city search, made only when somebody types a
 * name into "Search for a city", carries that name. Neither carries an account, a device or profile identifier,
 * or anything about what is installed or played.
 */
final class Weather {
    private static final String PREFS = "lab_settings";
    private static final String KEY_INTERNET = "internet", KEY_LOCATION = "location", KEY_FESTIVALS = "festivals";
    private static final String KEY_PLACE = "place";
    private static final String KEY_TEMP = "weather_temp", KEY_CODE = "weather_code", KEY_AT = "weather_at";
    private static final String KEY_FOR = "weather_for", KEY_DAY = "weather_day";
    /** Today's and tomorrow's sunrise and sunset at the weather place, in seconds: "rise,set,rise,set". */
    private static final String KEY_SUN = "weather_sun";
    /** Weather line on or off (Internet stays on for the rest), Fahrenheit, and whether the place follows the TV. */
    private static final String KEY_WEATHER = "weather_on", KEY_FAHRENHEIT = "fahrenheit", KEY_AUTO = "place_auto";
    /** A city chosen by search: its name, the region under it, and where it is. */
    private static final String KEY_CITY = "city_name", KEY_CITY_REGION = "city_region";
    private static final String KEY_CITY_LAT = "city_lat", KEY_CITY_LON = "city_lon";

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
    /** After a failed request the next one waits: 2, 4, 8, 16 and then 30 minutes. A good answer clears it. */
    private static int failures;
    private static long retryAt;
    private static String failedFor = "";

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
        if (!on) edit.remove(KEY_TEMP).remove(KEY_CODE).remove(KEY_AT).remove(KEY_FOR).remove(KEY_DAY).remove(KEY_SUN);
        edit.apply();
    }

    /** The weather line under the clock. Off, no weather request is made. */
    static boolean weatherOn(Context context) {
        return prefs(context).getBoolean(KEY_WEATHER, true);
    }

    static void setWeatherOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_WEATHER, on).apply();
    }

    static boolean fahrenheit(Context context) {
        return prefs(context).getBoolean(KEY_FAHRENHEIT, false);
    }

    static void setFahrenheit(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_FAHRENHEIT, on).apply();
    }

    /** True when the weather place follows the TV's own position: Location on, and no city chosen since. */
    static boolean auto(Context context) {
        return prefs(context).getBoolean(KEY_AUTO, true) && location(context);
    }

    static void setAuto(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_AUTO, on).apply();
    }

    /** The city chosen by search, or null: {name, region}. */
    static String[] city(Context context) {
        SharedPreferences p = prefs(context);
        String name = p.getString(KEY_CITY, null);
        return name == null ? null : new String[] {name, p.getString(KEY_CITY_REGION, "")};
    }

    /** Choosing a city stops the place following the TV, until "Use TV location" is switched back on. */
    static void setCity(Context context, String name, String region, double lat, double lon) {
        prefs(context).edit().putString(KEY_CITY, name).putString(KEY_CITY_REGION, region)
                .putFloat(KEY_CITY_LAT, (float) lat).putFloat(KEY_CITY_LON, (float) lon)
                .putBoolean(KEY_AUTO, false).apply();
    }

    /** Where the weather is for: the TV's position when it follows the TV, else the chosen city, else the default. */
    private static double[] target(Context context) {
        double[] here = position(context);
        if (here != null) return here;
        SharedPreferences p = prefs(context);
        if (p.getString(KEY_CITY, null) != null) {
            return new double[] {p.getFloat(KEY_CITY_LAT, 0), p.getFloat(KEY_CITY_LON, 0)};
        }
        return COORDS[place(context)];
    }

    private static String where(double[] at) {
        return String.format(Locale.US, "%.2f", at[0]) + "," + String.format(Locale.US, "%.2f", at[1]);
    }

    /** The name to show for the weather place. */
    static String placeName(Context context) {
        double[] here = position(context);
        if (here != null) return nearest(here);
        String[] city = city(context);
        return city != null ? city[0] : PLACES[place(context)];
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

    /**
     * The TV's last known position when the place follows the TV and the TV has one; otherwise null. Never asks
     * for a new fix.
     */
    static double[] position(Context context) {
        if (!auto(context)) return null;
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

    /** True when there is a reading to show: Internet and weather on, recent, and for the place now chosen. */
    private static boolean current(Context context) {
        if (!internet(context) || !weatherOn(context)) return false;
        SharedPreferences p = prefs(context);
        long at = p.getLong(KEY_AT, 0), now = System.currentTimeMillis();
        if (at <= 0 || at > now || now - at > STALE_MS) return false;
        return where(target(context)).equals(p.getString(KEY_FOR, ""));
    }

    /** "24° CLEAR", or null when there is no reading to show. In Fahrenheit when that is chosen. */
    static String line(Context context) {
        if (!current(context)) return null;
        SharedPreferences p = prefs(context);
        float celsius = p.getFloat(KEY_TEMP, 0);
        long shown = Math.round(fahrenheit(context) ? celsius * 9 / 5.0 + 32 : celsius);
        return (shown + "\u00B0 " + word(p.getInt(KEY_CODE, -1))).trim();
    }

    /** "29°", for one-line summaries; null when there is no reading. */
    static String degrees(Context context) {
        String line = line(context);
        return line == null ? null : line.substring(0, line.indexOf('\u00B0') + 1);
    }

    /** The outlined picture for the reading on show, or 0 for none. */
    /**
     * Whether the sun is up at the weather place. Worked out each time from that place's own sunrise and sunset,
     * so the picture changes at sunset and sunrise while the home screen stays open, between two readings.
     */
    private static boolean daylight(SharedPreferences p, long now) {
        String[] sun = p.getString(KEY_SUN, "").split(",");
        try {
            long last = 0;
            for (int i = 0; i + 1 < sun.length; i += 2) {
                long rise = Long.parseLong(sun[i]) * 1000, set = Long.parseLong(sun[i + 1]) * 1000;
                if (now >= rise && now < set) return true;
                last = Math.max(last, set);
            }
            // Before the last sunset known, and not between a sunrise and its sunset: night.
            if (last > 0 && now < last) return false;
            // Just after it: night until that day is over.
            if (last > 0 && now - last < 6 * 3600_000L) return false;
        } catch (NumberFormatException e) {
            // Falls through to the reading's own word for it.
        }
        if (p.contains(KEY_DAY)) return p.getBoolean(KEY_DAY, true);
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return hour >= 6 && hour < 18;
    }

    static int icon(Context context) {
        if (!current(context)) return 0;
        SharedPreferences p = prefs(context);
        int code = p.getInt(KEY_CODE, -1);
        boolean day = daylight(p, System.currentTimeMillis());
        if (code == 0 || code == 1) return day ? R.drawable.wx_clear_day : R.drawable.wx_clear_night;
        if (code == 2) return day ? R.drawable.wx_partly_cloudy_day : R.drawable.wx_partly_cloudy_night;
        if (code == 3) return R.drawable.wx_cloud;
        if (code == 45 || code == 48) return R.drawable.wx_foggy;
        if (code >= 51 && code <= 57) return R.drawable.wx_rainy_light;
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return R.drawable.wx_rainy;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return R.drawable.wx_weather_snowy;
        if (code >= 95) return R.drawable.wx_thunderstorm;
        return 0;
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
        if (!internet(context) || !weatherOn(context)) return;
        double[] here = target(context);
        final String lat = String.format(Locale.US, "%.2f", here[0]), lon = String.format(Locale.US, "%.2f", here[1]);
        final String where = lat + "," + lon;
        SharedPreferences p = prefs(context);
        long at = p.getLong(KEY_AT, 0), now = System.currentTimeMillis();
        // A reading kept from before sunrise and sunset were asked for is fetched again.
        boolean fresh = at > 0 && at <= now && now - at < REFRESH_MS && where.equals(p.getString(KEY_FOR, ""))
                && p.contains(KEY_SUN);
        synchronized (Weather.class) {
            if (fresh || busy) return;
            // Still waiting after a failure, unless the place has changed since.
            if (failures > 0 && where.equals(failedFor) && android.os.SystemClock.elapsedRealtime() < retryAt) return;
            busy = true;
        }
        new Thread(() -> {
            HttpURLConnection c = null;
            boolean ok = false;
            try {
                // Internet may have been switched off since the check above.
                if (!internet(context) || !weatherOn(context)) {
                    ok = true;
                    return;
                }
                c = (HttpURLConnection) new URL("https://api.open-meteo.com/v1/forecast?latitude=" + lat
                        + "&longitude=" + lon + "&current=temperature_2m,weather_code,is_day"
                        + "&daily=sunrise,sunset&timeformat=unixtime&timezone=auto&forecast_days=2").openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                // A plain name in place of Android's default, which carries the TV's model and build.
                c.setRequestProperty("User-Agent", "SceneType");
                if (c.getResponseCode() == 200) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    try (InputStream in = c.getInputStream()) {
                        byte[] buffer = new byte[4096];
                        int n;
                        while ((n = in.read(buffer)) > 0 && out.size() < 64 * 1024) out.write(buffer, 0, n);
                    }
                    JSONObject all = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
                    JSONObject current = all.getJSONObject("current"), daily = all.optJSONObject("daily");
                    StringBuilder sun = new StringBuilder();
                    org.json.JSONArray rises = daily != null ? daily.optJSONArray("sunrise") : null;
                    org.json.JSONArray sets = daily != null ? daily.optJSONArray("sunset") : null;
                    for (int i = 0; rises != null && sets != null && i < rises.length() && i < sets.length(); i++) {
                        sun.append(sun.length() > 0 ? "," : "").append(rises.optLong(i)).append(',').append(sets.optLong(i));
                    }
                    ok = true;
                    // Internet may have been switched off while the request was in the air.
                    if (internet(context) && weatherOn(context)) {
                        prefs(context).edit().putFloat(KEY_TEMP, (float) current.getDouble("temperature_2m"))
                                .putInt(KEY_CODE, current.optInt("weather_code", -1))
                                .putBoolean(KEY_DAY, current.optInt("is_day", 1) != 0)
                                .putString(KEY_SUN, sun.toString())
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
                    if (ok) {
                        failures = 0;
                    } else {
                        failures = Math.min(failures + 1, 5);
                        failedFor = where;
                        retryAt = android.os.SystemClock.elapsedRealtime()
                                + Math.min(30, 1L << failures) * 60_000L;
                    }
                }
            }
        }, "weather").start();
    }

    /** One answer of the city search. */
    static final class City {
        String name, region;
        double lat, lon;
    }

    interface Found {
        /** Called on a worker thread: the cities found (possibly none), or null when the search could not be made. */
        void found(java.util.List<City> cities);
    }

    /**
     * Looks a typed name up with Open-Meteo's place search. The request carries the typed name and nothing else.
     * Does nothing with Internet off.
     */
    static void search(final Context context, final String typed, final Found done) {
        if (!internet(context)) {
            done.found(null);
            return;
        }
        new Thread(() -> {
            HttpURLConnection c = null;
            java.util.List<City> cities = null;
            try {
                c = (HttpURLConnection) new URL("https://geocoding-api.open-meteo.com/v1/search?count=6&language=en"
                        + "&format=json&name=" + java.net.URLEncoder.encode(typed, "UTF-8")).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("User-Agent", "SceneType");
                if (c.getResponseCode() == 200) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    try (InputStream in = c.getInputStream()) {
                        byte[] buffer = new byte[4096];
                        int n;
                        while ((n = in.read(buffer)) > 0 && out.size() < 64 * 1024) out.write(buffer, 0, n);
                    }
                    JSONObject answer = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
                    org.json.JSONArray results = answer.optJSONArray("results");
                    cities = new java.util.ArrayList<>();
                    for (int i = 0; results != null && i < results.length() && cities.size() < 6; i++) {
                        JSONObject r = results.getJSONObject(i);
                        City city = new City();
                        city.name = r.optString("name", "");
                        String state = r.optString("admin1", ""), country = r.optString("country", "");
                        city.region = state.isEmpty() ? country : country.isEmpty() ? state : state + ", " + country;
                        city.lat = r.optDouble("latitude", Double.NaN);
                        city.lon = r.optDouble("longitude", Double.NaN);
                        if (!city.name.isEmpty() && !Double.isNaN(city.lat) && !Double.isNaN(city.lon)) cities.add(city);
                    }
                }
            } catch (Exception offline) {
                cities = null;
            } finally {
                if (c != null) c.disconnect();
            }
            done.found(cities);
        }, "city-search").start();
    }
}
