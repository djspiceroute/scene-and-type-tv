package io.github.djspiceroute.sceneandtype;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import java.util.HashSet;
import java.util.Set;

/**
 * Makes Scene & Type the TV's home screen while this helper is switched on in the TV's accessibility settings, and does
 * nothing at all while it is off (the state it is installed in). Nothing else decides which app Home opens: the
 * manifest declares no HOME activity, so switching this helper off puts the TV back exactly as it was.
 *
 * On: the remote's Home button opens Scene & Type, and the stock Google TV home screen, which Android still shows when an
 * app is left with Back or the TV is switched on, is sent to Scene & Type as well.
 *
 * Safety: if Scene & Type failed to come up twice in a row, this helper steps aside: Home goes to the stock Google TV
 * home screen, as it does when the helper is not running at all. Opening Scene & Type from its tile there, and having
 * it stay up, puts the helper back to work.
 *
 * Switch on:  tools/home-button-on.sh     Switch off: tools/home-button-off.sh
 *
 * The technique (an accessibility service that answers the Home key, so no HOME activity is needed) and the
 * structure of this class follow HomeKeyService in cleanyourtv, https://github.com/Gathin23/cleanyourtv,
 * Copyright (c) 2026 Gathin, MIT License. See NOTICE.md.
 */
public class HomeKeyService extends AccessibilityService {

    private static final String PREFS = "home_guard";
    private static final String STARTS = "unfinished_starts";
    private static final String STOCK = "com.google.android.apps.tv.launcherx";

    /** Three buttons on the Sony remote this was built with, by scancode: settings, YouTube, Prime Video. */
    private static final int SCAN_SETTINGS = 646, SCAN_YOUTUBE = 485, SCAN_PRIME = 490;

    /** The stock launcher's home activities, by class name. Filled by {@link #stockHome()}. */
    private final Set<String> stockHome = new HashSet<>();

    /**
     * Looked up when first needed, and again for as long as nothing was found. This helper is started before
     * the TV has unlocked its storage after a cold start, and a lookup made at that moment finds nothing.
     */
    private Set<String> stockHome() {
        if (stockHome.isEmpty()) {
            try {
                Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(STOCK);
                int both = android.content.pm.PackageManager.MATCH_DIRECT_BOOT_AWARE
                        | android.content.pm.PackageManager.MATCH_DIRECT_BOOT_UNAWARE;
                for (ResolveInfo info : getPackageManager().queryIntentActivities(home, both)) {
                    if (info.activityInfo != null) stockHome.add(info.activityInfo.name);
                }
            } catch (RuntimeException ignored) {
            }
        }
        return stockHome;
    }

    /** Scene & Type's own storage cannot be read or written until the TV has unlocked it after a cold start. */
    private boolean unlocked() {
        try {
            android.os.UserManager um = (android.os.UserManager) getSystemService(USER_SERVICE);
            return um == null || um.isUserUnlocked();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** MainActivity.onCreate: one more start that has not yet been seen to work. */
    static void starting(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit().putInt(STARTS, prefs.getInt(STARTS, 0) + 1).commit();
    }

    /** MainActivity, a few seconds after it has been on screen: Scene & Type works. */
    static void started(Context context) {
        context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(STARTS, 0).apply();
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        stockHome();
        if (!unlocked()) {
            // The TV is starting: use the wait for unlock to read the wallpaper and fonts ahead.
            Warm.start(this);
            // A cold start: open Scene & Type the moment the TV unlocks its storage, without waiting for the stock
            // home screen to finish drawing first. The stock screen is still sent here when it arrives.
            try {
                registerReceiver(new android.content.BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        try {
                            unregisterReceiver(this);
                        } catch (RuntimeException ignored) {
                        }
                        stockHome.clear();
                        stockHome();
                        if (!steppedAside()) open(new Intent(HomeKeyService.this, MainActivity.class));
                    }
                }, new android.content.IntentFilter(Intent.ACTION_USER_UNLOCKED));
            } catch (RuntimeException ignored) {
            }
        }
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        boolean released = event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled();
        if (event.getKeyCode() == KeyEvent.KEYCODE_HOME) {
            // Stepped aside: the key goes on to Android, which opens the stock home screen.
            if (steppedAside()) return false;
            if (released) {
                long now = event.getEventTime();
                boolean second = homeAt > 0 && now - homeAt <= DOUBLE_MS && doublePressOn();
                // The first press always opens Home at once. A second one close behind goes back to the last app.
                homeAt = second ? 0 : now;
                if (!second || !openLastApp()) openHome();
            }
            return true;
        }
        switch (event.getScanCode()) {
            case SCAN_SETTINGS:
                if (released) open(new Intent(Settings.ACTION_SETTINGS));
                return true;
            case SCAN_YOUTUBE:
                return app("com.google.android.youtube.tv", released);
            case SCAN_PRIME:
                return app("com.amazon.amazonvideo.livingroom", released);
            default:
                return false;
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName(), cls = event.getClassName();
        if (pkg == null || !unlocked()) return;
        remember(pkg.toString());
        if (cls != null && STOCK.contentEquals(pkg) && stockHome().contains(cls.toString())
                && !steppedAside()) open(new Intent(this, MainActivity.class));
    }

    @Override
    public void onInterrupt() {
    }

    /**
     * Scene & Type failed to come up twice in a row and has not been seen working since. Also while the TV's storage is
     * still locked after a cold start, or cannot be read: Scene & Type cannot run then, so the stock home screen stands in.
     */
    private boolean steppedAside() {
        if (!unlocked()) return true;
        try {
            return getSharedPreferences(PREFS, MODE_PRIVATE).getInt(STARTS, 0) >= 2;
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Two Home presses this close together count as a double press. */
    private static final long DOUBLE_MS = 450;
    private static final String LAST_APP = "last_app", DOUBLE = "double_home";
    /** Never the "last app": the home screens, and the system's own screens that pass in front of apps. */
    private static final Set<String> NOT_APPS = new HashSet<>(java.util.Arrays.asList(
            "com.gathin.tvhome" /* cleanyourtv's launcher */, STOCK, "com.google.android.tvlauncher", "com.android.tv.settings",
            "com.android.systemui", "android", "com.google.android.packageinstaller", "com.android.packageinstaller",
            "com.google.android.permissioncontroller", "com.google.android.gms", "com.sony.dtv.configsettings"));
    private long homeAt;
    private String lastApp;

    private boolean doublePressOn() {
        try {
            return doublePress(this);
        } catch (RuntimeException e) {
            return false;
        }
    }

    static boolean doublePress(Context context) {
        return context.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(DOUBLE, true);
    }

    static void setDoublePress(Context context, boolean on) {
        context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(DOUBLE, on).apply();
    }

    /** Notes the app that has come to the front, if it is one a person opens; kept across standby and restarts. */
    private void remember(String pkg) {
        if (pkg.equals(lastApp) || pkg.equals(getPackageName()) || NOT_APPS.contains(pkg)) return;
        if (launchOf(pkg) == null) return;
        lastApp = pkg;
        try {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(LAST_APP, pkg).apply();
        } catch (RuntimeException e) {
            return;
        }
        // However it was opened (a remote button, another app), it counts as recently played. Stays on the TV.
        new Thread(() -> Recents.record(getApplicationContext(), pkg, null, null), "recents").start();
    }

    private Intent launchOf(String pkg) {
        try {
            Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
            return launch != null ? launch : getPackageManager().getLaunchIntentForPackage(pkg);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** False when there is no last app, or it is gone: the caller then stays on Home. */
    private boolean openLastApp() {
        String pkg = lastApp;
        try {
            if (pkg == null) pkg = getSharedPreferences(PREFS, MODE_PRIVATE).getString(LAST_APP, null);
        } catch (RuntimeException e) {
            return false;
        }
        if (pkg == null) return false;
        Intent launch = launchOf(pkg);
        return launch != null && open(launch);
    }

    /** Opens Scene & Type. If Android refuses, the stock home screen is opened in its place, so Home never does nothing. */
    private void openHome() {
        if (open(new Intent(this, MainActivity.class))) return;
        open(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(STOCK));
    }

    /** An app button: consumed only when the app is there to open, so a missing app leaves the key to the TV. */
    private boolean app(String pkg, boolean released) {
        Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        if (launch == null) return false;
        if (released) open(launch);
        return true;
    }

    private boolean open(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
