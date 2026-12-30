package io.github.djspiceroute.sceneandtype;

import android.content.ComponentName;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Learns what is playing, for the Recently played row: title, app, time and a small picture.
 *
 * Android only tells an app about other apps' media sessions when that app is an enabled notification
 * listener, so this is one. The system starts it only after the TV's owner has allowed notification access
 * for this app; until then it does not run and the row shows launches made from this home screen.
 *
 * It also serves three things on the home screen, all held in memory only and never stored or sent: the music
 * app that is playing (for the music control), the title and app name of a notification that has just arrived
 * (for the brief notice line), and whether the TV's system update has a notification up (for the chip in the
 * top bar). Of a notification it reads the title and the package name, nothing else.
 */
public final class MediaWatchService extends NotificationListenerService
        implements MediaSessionManager.OnActiveSessionsChangedListener {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<MediaSession.Token, MediaController> controllers = new HashMap<>();
    private final Map<MediaSession.Token, MediaController.Callback> callbacks = new HashMap<>();
    /** The last title recorded per app, so a pause and resume of the same title writes nothing. */
    private final Map<String, String> lastTitle = new HashMap<>();
    /** A cheap fingerprint of the last picture recorded per app. */
    private final Map<String, Long> lastArt = new HashMap<>();
    /** Apps now playing without a title, so each stretch of playing is noted once. */
    private final Set<String> untitled = new HashSet<>();
    private MediaSessionManager manager;

    /** The music apps whose playback gets a control on the home screen. */
    static final Set<String> MUSIC_APPS = new HashSet<>(java.util.Arrays.asList(
            "com.spotify.tv.android", "com.spotify.music", "com.google.android.youtube.tvmusic",
            "com.google.android.apps.youtube.music", "com.aspiro.tidal", "com.apple.android.music",
            "com.amazon.music.tv", "com.amazon.mp3", "com.jio.media.jiobeats", "com.gaana", "com.bsbportal.music"));
    /** Where the TV's system update announces itself. */
    private static final Set<String> UPDATE_APPS = new HashSet<>(java.util.Arrays.asList(
            "com.sony.dtv.systemupdate", "com.sony.dtv.update", "com.android.systemupdate"));
    /** Never worth a notice line: stores, launchers, casting, the remote's service and the home screens. */
    private static final Set<String> QUIET_APPS = new HashSet<>(java.util.Arrays.asList(
            "com.android.vending", "com.google.android.apps.mediashell", "com.google.android.tv.remote.service",
            "com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher", "com.google.android.gms",
            "android", "com.android.systemui"));

    /** A music app's session that is playing, or was paused, else null. Read on the main thread. */
    static volatile MediaController music;
    /** The home screen, while it is in front: told when any of the fields here change. */
    static volatile Runnable onChange;
    static volatile boolean updateWaiting;
    static volatile android.app.PendingIntent updateIntent;
    static volatile String noticeTitle, noticeApp;
    static volatile long noticeAt;

    private void changed() {
        Runnable r = onChange;
        if (r != null) r.run();
    }

    /**
     * Music apps seen playing since this service started. A paused session counts only for these: some apps
     * (Spotify, woken by the TV's Cast service at startup) report "paused" with an old track nobody was playing.
     */
    private final Set<String> played = new HashSet<>();

    /** Prefers the music app that is playing; failing that one that was playing and is paused. */
    private void pickMusic() {
        MediaController playing = null, paused = null;
        for (MediaController c : controllers.values()) {
            String pkg = c.getPackageName();
            PlaybackState state = c.getPlaybackState();
            if (pkg == null || state == null || !MUSIC_APPS.contains(pkg)) continue;
            if (state.getState() == PlaybackState.STATE_PLAYING || state.getState() == PlaybackState.STATE_BUFFERING) {
                playing = c;
                played.add(pkg);
            } else if (state.getState() == PlaybackState.STATE_PAUSED && played.contains(pkg)) {
                paused = c;
            }
        }
        music = playing != null ? playing : paused;
        changed();
    }

    @Override
    public void onNotificationPosted(android.service.notification.StatusBarNotification sbn) {
        if (sbn == null) return;
        final String pkg = sbn.getPackageName();
        final android.app.Notification n = sbn.getNotification();
        if (pkg == null || n == null) return;
        if (UPDATE_APPS.contains(pkg)) {
            handler.post(this::scanUpdates);
            return;
        }
        CharSequence title = n.extras == null ? null : n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE);
        if (title == null || title.toString().trim().isEmpty()) return;
        if ((n.flags & (android.app.Notification.FLAG_ONGOING_EVENT | android.app.Notification.FLAG_FOREGROUND_SERVICE
                | android.app.Notification.FLAG_GROUP_SUMMARY)) != 0 || !sbn.isClearable()) return;
        if (QUIET_APPS.contains(pkg) || MUSIC_APPS.contains(pkg) || pkg.equals(getPackageName())
                || pkg.startsWith("com.gathin.tvhome")) return;
        String category = n.category;
        if (android.app.Notification.CATEGORY_PROMO.equals(category)
                || android.app.Notification.CATEGORY_RECOMMENDATION.equals(category)
                || android.app.Notification.CATEGORY_TRANSPORT.equals(category)
                || android.app.Notification.CATEGORY_SERVICE.equals(category)) return;
        String app = pkg;
        try {
            app = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        final String name = app, text = title.toString().trim();
        handler.post(() -> {
            noticeTitle = text;
            noticeApp = name;
            noticeAt = android.os.SystemClock.elapsedRealtime();
            changed();
        });
    }

    @Override
    public void onNotificationRemoved(android.service.notification.StatusBarNotification sbn) {
        if (sbn != null && UPDATE_APPS.contains(sbn.getPackageName())) handler.post(this::scanUpdates);
    }

    /** Is a titled notification from the TV's system update up right now? */
    private void scanUpdates() {
        boolean waiting = false;
        android.app.PendingIntent intent = null;
        try {
            android.service.notification.StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (android.service.notification.StatusBarNotification sbn : active) {
                    android.app.Notification n = sbn.getNotification();
                    if (n == null || !UPDATE_APPS.contains(sbn.getPackageName())) continue;
                    CharSequence title = n.extras == null ? null
                            : n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE);
                    if (title == null || title.toString().trim().isEmpty()) continue;
                    waiting = true;
                    if (n.contentIntent != null) intent = n.contentIntent;
                }
            }
        } catch (RuntimeException ignored) {
        }
        updateWaiting = waiting;
        updateIntent = intent;
        changed();
    }

    @Override
    public void onListenerConnected() {
        manager = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
        if (manager == null) return;
        ComponentName self = new ComponentName(this, MediaWatchService.class);
        try {
            manager.addOnActiveSessionsChangedListener(this, self, handler);
            onActiveSessionsChanged(manager.getActiveSessions(self));
        } catch (SecurityException ignored) {
            // Access was taken away between the bind and this call.
        }
        scanUpdates();
    }

    @Override
    public void onListenerDisconnected() {
        if (manager != null) manager.removeOnActiveSessionsChangedListener(this);
        for (Map.Entry<MediaSession.Token, MediaController> e : controllers.entrySet()) {
            e.getValue().unregisterCallback(callbacks.get(e.getKey()));
        }
        controllers.clear();
        callbacks.clear();
        music = null;
        updateWaiting = false;
        updateIntent = null;
        changed();
    }

    @Override
    public void onActiveSessionsChanged(List<MediaController> active) {
        Set<MediaSession.Token> present = new HashSet<>();
        if (active != null) {
            for (final MediaController controller : active) {
                MediaSession.Token token = controller.getSessionToken();
                present.add(token);
                if (controllers.containsKey(token)) continue;
                MediaController.Callback callback = new MediaController.Callback() {
                    @Override
                    public void onPlaybackStateChanged(PlaybackState state) {
                        check(controller);
                    }

                    @Override
                    public void onMetadataChanged(MediaMetadata metadata) {
                        check(controller);
                    }
                };
                controller.registerCallback(callback, handler);
                controllers.put(token, controller);
                callbacks.put(token, callback);
                check(controller);
            }
        }
        for (MediaSession.Token token : new HashSet<>(controllers.keySet())) {
            if (present.contains(token)) continue;
            controllers.remove(token).unregisterCallback(callbacks.remove(token));
        }
        pickMusic();
    }

    /** Records the session's title when it changes, and its picture when that follows. */
    private void check(MediaController controller) {
        pickMusic();
        final String pkg = controller.getPackageName();
        if (pkg == null || pkg.equals(getPackageName())) return;
        PlaybackState state = controller.getPlaybackState();
        if (state == null || state.getState() != PlaybackState.STATE_PLAYING) {
            untitled.remove(pkg);
            return;
        }
        MediaMetadata metadata = controller.getMetadata();
        CharSequence text = metadata == null ? null : metadata.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        if ((text == null || text.length() == 0) && metadata != null) {
            text = metadata.getText(MediaMetadata.METADATA_KEY_TITLE);
        }
        if (text == null || text.length() == 0) {
            // Some apps play without saying what: note that the app played, once per stretch of playing.
            if (untitled.add(pkg)) {
                new Thread(() -> Recents.record(getApplicationContext(), pkg, null, null), "recents").start();
            }
            return;
        }
        final String title = text.toString();
        Bitmap art = metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (art == null) art = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        long print = fingerprint(art);
        Long before = lastArt.get(pkg);
        boolean newTitle = !title.equals(lastTitle.get(pkg));
        // Apps often publish the new title first and the new picture a moment later,
        // so a picture that still matches the previous title's is left out until it changes.
        boolean stale = art != null && before != null && before == print;
        if (!newTitle && (art == null || stale)) return;
        lastTitle.put(pkg, title);
        if (art != null && !stale) lastArt.put(pkg, print);
        if (stale) art = null;
        final Bitmap picture = art;
        // Scaling and writing the picture stay off the main thread.
        new Thread(() -> Recents.record(getApplicationContext(), pkg, title, picture), "recents").start();
    }

    private static long fingerprint(Bitmap art) {
        if (art == null || art.isRecycled()) return 0;
        long hash = art.getWidth() * 31L + art.getHeight();
        try {
            for (int y = 1; y <= 6; y++) {
                for (int x = 1; x <= 6; x++) {
                    hash = hash * 1000003L + art.getPixel(art.getWidth() * x / 7, art.getHeight() * y / 7);
                }
            }
        } catch (RuntimeException ignored) {
            // A hardware bitmap cannot be sampled; its size alone has to do.
        }
        return hash;
    }
}
