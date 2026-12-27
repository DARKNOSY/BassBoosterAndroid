package com.bassbooster;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Provides access to the active media sessions and skips blocked artists.
 * Notification access is required by MediaSessionManager; notifications are not read.
 */
public class PlayerListener extends NotificationListenerService {
    static PlayerListener instance;   // main thread only
    static Runnable onChange;

    private MediaSessionManager manager;
    private final Map<MediaController, MediaController.Callback> players = new HashMap<>();
    private final List<MediaController> order = new ArrayList<>();
    private final ArrayList<Long> skips = new ArrayList<>();
    private String lastSkipped = "";
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = this::watch;

    static boolean allowed(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(new ComponentName(c, PlayerListener.class).flattenToString());
    }

    @Override public void onListenerConnected() {
        instance = this;
        manager = getSystemService(MediaSessionManager.class);
        ComponentName me = new ComponentName(this, PlayerListener.class);
        manager.addOnActiveSessionsChangedListener(sessionsChanged, me);
        watch(manager.getActiveSessions(me));
    }
    @Override public void onListenerDisconnected() { close(); }
    @Override public void onDestroy() { close(); super.onDestroy(); }

    private void close() {
        if (instance != this) return;
        instance = null;
        manager.removeOnActiveSessionsChangedListener(sessionsChanged);
        watch(null);
    }

    private void watch(List<MediaController> now) {
        for (Map.Entry<MediaController, MediaController.Callback> e : players.entrySet()) e.getKey().unregisterCallback(e.getValue());
        players.clear(); order.clear();
        if (now != null) for (MediaController c : now) {
            MediaController.Callback cb = new MediaController.Callback() {
                @Override public void onMetadataChanged(MediaMetadata m) { skipIfBlocked(c); changed(); }
                @Override public void onPlaybackStateChanged(PlaybackState s) { skipIfBlocked(c); changed(); }
            };
            c.registerCallback(cb);
            players.put(c, cb); order.add(c);
        }
        changed();
    }
    private static void changed() { if (onChange != null) onChange.run(); }

    static boolean playing(MediaController c) {
        PlaybackState s = c == null ? null : c.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    static MediaController current() {
        if (instance == null) return null;
        MediaController paused = null;
        for (MediaController c : instance.order) {
            if (playing(c)) return c;
            if (paused == null && c.getMetadata() != null && c.getPlaybackState() != null) paused = c;
        }
        return paused;
    }

    static String text(MediaMetadata m, String... keys) {
        if (m != null) for (String k : keys) { String s = m.getString(k); if (s != null && !s.isEmpty()) return s; }
        return "";
    }
    static String artist(MediaMetadata m) {
        return text(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
    }

    /** Returns true if any artist in a combined artist string is in the list. */
    static boolean blocked(String artists, Set<String> list) {
        String all = artists.toLowerCase(Locale.ROOT).trim();
        for (String name : list) {
            String n = name.toLowerCase(Locale.ROOT).trim();
            if (n.isEmpty()) continue;
            if (all.equals(n)) return true;
            for (String part : all.split("\\s*(,|;|&|\\bfeat\\.?|\\bft\\.?|•)\\s*")) if (part.trim().equals(n)) return true;
        }
        return false;
    }

    private void skipIfBlocked(MediaController c) {
        MediaMetadata m = c.getMetadata();
        if (m == null || !playing(c) || !blocked(artist(m), Prefs.names(this, "blocked"))) return;
        String song = text(m, MediaMetadata.METADATA_KEY_TITLE) + "|" + artist(m);
        long now = SystemClock.elapsedRealtime();
        skips.removeIf(t -> now - t > 60_000);
        boolean justDone = song.equals(lastSkipped) && !skips.isEmpty() && now - skips.get(skips.size() - 1) < 3000;
        if (justDone || skips.size() >= 8) return;   // limit consecutive skips
        skips.add(now); lastSkipped = song;
        c.getTransportControls().skipToNext();
    }
}
