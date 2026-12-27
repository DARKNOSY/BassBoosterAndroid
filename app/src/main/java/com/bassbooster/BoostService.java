package com.bassbooster;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Foreground service that attaches effects to the audio sessions of music apps. */
public class BoostService extends Service {
    static final String OFF = "com.bassbooster.OFF";
    private static final String OPEN = AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION;
    private static final String CLOSE = AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION;
    private static final int GLOBAL = 0, MAX_SESSIONS = 8, RETRIES = 3;
    static BoostService instance;   // main thread only

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<Integer, Booster> boosters = new HashMap<>();
    private LinkedHashMap<Integer, String> sessions = new LinkedHashMap<>();
    private boolean updatePending;
    private int failures;
    private Sound sound = new Sound();
    private final Runnable update = () -> { updatePending = false; sync(); };
    private final Runnable spin = new Runnable() {
        @Override public void run() {
            position();
            if (sound.get("spin") > 0) handler.postDelayed(this, getSystemService(AudioManager.class).isMusicActive() ? 40 : 1000);
        }
    };

    static boolean start(Context c) {
        try { c.startForegroundService(new Intent(c, BoostService.class)); return true; }
        catch (RuntimeException e) { Log.w("Bass", "Could not start", e); return false; }
    }

    /** Stores or removes the session described by an audio effect broadcast. */
    static void remember(Context c, Intent i) {
        int id = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1);
        if (id <= 0) return;
        LinkedHashMap<Integer, String> m = instance != null ? instance.sessions : Prefs.loadSessions(c);
        String pkg = i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME);
        String known = m.remove(id);
        if (!CLOSE.equals(i.getAction())) {
            m.put(id, pkg != null ? pkg : known != null ? known : "");
            while (m.size() > MAX_SESSIONS) m.remove(m.keySet().iterator().next());
        }
        Prefs.saveSessions(c, m);
        if (pkg != null) Prefs.change(c, "apps", pkg, true);
        if (instance != null) instance.sync();
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { remember(c, i); }
    };

    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")   // flag requires API 33
    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        sessions = Prefs.loadSessions(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("bass", "Bass Booster", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent off = PendingIntent.getService(this, 1, new Intent(this, BoostService.class).setAction(OFF), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "bass").setSmallIcon(R.drawable.ic_note)
            .setContentTitle("Bass Booster is on").setContentText("Tap to open")
            .setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder(null, "Turn off", off).build()).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);

        IntentFilter f = new IntentFilter(OPEN);
        f.addAction(CLOSE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, RECEIVER_EXPORTED); else registerReceiver(receiver, f);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && OFF.equals(i.getAction())) Prefs.get(this).edit().putBoolean("on", false).apply();
        if (!Prefs.on(this)) { stopSelf(); return START_NOT_STICKY; }
        sync();
        BoostTile.refresh(this);
        return START_STICKY;
    }

    void settingsChanged() { if (!updatePending) { updatePending = true; handler.postDelayed(update, 40); } }

    /** Returns the audio session of a package, or 0 if unknown. */
    int sessionOf(String pkg) {
        int found = GLOBAL;
        for (Map.Entry<Integer, String> e : sessions.entrySet()) if (e.getValue().equals(pkg)) found = e.getKey();
        return found;
    }

    private void position() {
        float volume = Curve.volumeDb(sound.get("volume"));
        double pan = sound.get("balance") / 100.0;
        int depth = sound.get("spin");
        if (depth > 0) pan += depth / 100.0 * Math.sin(2 * Math.PI * SystemClock.uptimeMillis() / (1000.0 * sound.get("spinSec")));
        float[] sides = Curve.panDb(pan);
        for (Booster b : boosters.values())
            try { b.setSides(volume + sides[0], volume + sides[1]); } catch (RuntimeException e) { Log.w("Bass", "Position failed", e); }
    }

    /** Attaches, updates and releases effects to match the sessions and settings. */
    private void sync() {
        // Global and per-app effects are mutually exclusive to avoid processing audio twice.
        Set<Integer> wanted = new LinkedHashSet<>();
        Set<String> excluded = Prefs.names(this, "excluded");
        if (Prefs.wholePhone(this) || sessions.isEmpty()) wanted.add(GLOBAL);
        else for (Map.Entry<Integer, String> e : sessions.entrySet()) if (!excluded.contains(e.getValue())) wanted.add(e.getKey());
        sound = Prefs.sound(this);

        List<Integer> stale = new ArrayList<>(boosters.keySet());
        stale.removeAll(wanted);
        for (int s : stale) drop(s);
        for (int s : wanted) if (!tryApply(s)) { drop(s); tryApply(s); }   // retry once after an audio server restart
        // Effect creation can fail briefly while a previous instance is released.
        if (boosters.keySet().containsAll(wanted)) failures = 0;
        else if (failures < RETRIES) { failures++; handler.postDelayed(update, 700); }
        handler.removeCallbacks(spin);
        spin.run();
    }

    private boolean tryApply(int s) {
        Booster b = boosters.get(s);
        if (b == null) {
            b = Booster.create(s, failures >= RETRIES);
            if (b == null) return false;
            boosters.put(s, b);
        }
        try { b.apply(sound, new Booster.Limit(Prefs.flag(this, "limiter", true), -Prefs.num(this, "ceiling", 2), new float[]{4, 20, 50}[Prefs.num(this, "grip", 1)])); return true; }
        catch (RuntimeException e) { Log.w("Bass", "Effect failed on session " + s, e); drop(s); return false; }
    }

    private void drop(int s) { Booster b = boosters.remove(s); if (b != null) b.release(); }

    String status() {
        if (boosters.isEmpty() && !Prefs.wholePhone(this) && !sessions.isEmpty() && Prefs.names(this, "excluded").containsAll(sessions.values())) return "This app is turned off in Settings";
        if (boosters.isEmpty()) return "Audio effects unavailable. Close other equalizer apps and restart playback.";
        if (boosters.containsKey(GLOBAL)) return Prefs.wholePhone(this) ? "Whole phone mode"
            : PlayerListener.playing(PlayerListener.current()) ? "Not connected. Playback may be on another device." : "Waiting for playback";
        Set<String> names = new LinkedHashSet<>();
        for (int s : boosters.keySet()) names.add(label(this, sessions.get(s)));
        return "Connected to " + String.join(", ", names);
    }

    static String label(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return "a music app";
        PackageManager pm = c.getPackageManager();
        try { return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); }
        catch (PackageManager.NameNotFoundException e) { return pkg; }
    }

    @Override public void onDestroy() {
        instance = null;
        handler.removeCallbacksAndMessages(null);
        BoostTile.refresh(this);
        unregisterReceiver(receiver);
        for (int s : new ArrayList<>(boosters.keySet())) drop(s);
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
