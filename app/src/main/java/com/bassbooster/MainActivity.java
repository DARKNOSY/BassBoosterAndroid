package com.bassbooster;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaMetadata;
import android.media.audiofx.AudioEffect;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

public class MainActivity extends Activity {
    private static final String SPOTIFY = "com.spotify.music";
    private static final int BG = 0xFF120C14, CARD = 0xE6211826, BUTTON = 0xFF3A2E42, DIM = 0xFFB8AEBE;
    private static final int[] COLORS = {0xFFFF1744, 0xFFFF6D00, 0xFFFFC400, 0xFF1DB954, 0xFF00E5FF, 0xFF448AFF, 0xFFB388FF, 0xFFFF4FA3};
    private static final String[] COLOR_NAMES = {"Red", "Orange", "Yellow", "Green", "Cyan", "Blue", "Purple", "Pink"};
    private static final String[] TABS = {"Player", "Sound", "Mixes", "Settings"};
    private static final int[] TAB_ICONS = {R.drawable.ic_note, R.drawable.ic_tune, R.drawable.ic_grid, R.drawable.ic_gear};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int tab, accent;
    private LinearLayout root;
    private ScrollView scroll;
    private int shownTab = -1;
    private TextView status;
    private Switch power;
    private boolean quiet, resumed;
    private StageView stage;
    private TextView title, artist, elapsed, length;
    private SeekBar progress;
    private ImageButton play;
    private boolean seeking, hadAccess, hadPlayer;
    private Bitmap coverSeen;

    private final Runnable ticker = new Runnable() {
        @Override public void run() { showStatus(); showPlayer(); handler.postDelayed(this, 500); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) tab = b.getInt("tab");
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS) && !Prefs.flag(this, "asked", false)) {
            Prefs.get(this).edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        fromEqualizerButton(getIntent());
        build();
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("tab", tab); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); fromEqualizerButton(i); }

    /** Handles the audio session passed in by a music app's equalizer setting. */
    private void fromEqualizerButton(Intent i) {
        if (i == null || i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1) <= 0) return;
        if (i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) == null && getCallingPackage() != null)
            i.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, getCallingPackage());
        BoostService.remember(this, i);
        setResult(RESULT_OK);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (Prefs.on(this) && BoostService.instance == null) BoostService.start(this);
        PlayerListener.onChange = this::showPlayer;
        build();
        handler.postDelayed(ticker, 300);
    }
    @Override protected void onPause() {
        super.onPause();
        resumed = false;
        PlayerListener.onChange = null;
        handler.removeCallbacks(ticker);
        if (stage != null) stage.setRunning(false);
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == 2 && !granted(Manifest.permission.RECORD_AUDIO)) {
            if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
        build();
    }
    private boolean granted(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }


    private void build() {
        if (stage != null) stage.setRunning(false);
        stage = null; title = null; coverSeen = null;
        accent = COLORS[Math.min(COLORS.length - 1, Prefs.num(this, "accent", 0))];
        root = column();
        root.setFitsSystemWindows(true);

        LinearLayout head = column();
        head.setPadding(dp(20), dp(8), dp(20), dp(8));
        power = toggle(head, "Bass Booster", 22, Prefs.on(this), on -> { Prefs.get(this).edit().putBoolean("on", on == 1).apply(); changed(); });
        power.setTypeface(Typeface.DEFAULT_BOLD);
        status = text("", 13, DIM);
        head.addView(status);
        root.addView(head);

        LinearLayout page = column();
        page.setPadding(dp(16), dp(4), dp(16), dp(16));
        if (tab == 0) playerPage(page); else if (tab == 1) soundPage(page); else if (tab == 2) mixesPage(page); else settingsPage(page);
        int keep = scroll != null && shownTab == tab ? scroll.getScrollY() : 0;
        shownTab = tab;
        scroll = new ScrollView(this);
        scroll.addView(page);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(0xFF1A121E);
        for (int i = 0; i < TABS.length; i++) {
            int t = i;
            TextView v = text(TABS[i], 12, i == tab ? accent : DIM);
            v.setGravity(Gravity.CENTER); v.setPadding(0, dp(8), 0, dp(8)); v.setMinHeight(dp(56));
            Drawable icon = getDrawable(TAB_ICONS[i]).mutate();
            icon.setTint(i == tab ? accent : DIM); icon.setBounds(0, 0, dp(24), dp(24));
            v.setCompoundDrawables(null, icon, null, null);
            v.setSelected(i == tab);
            v.setOnClickListener(x -> { tab = t; build(); });
            bar.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(bar);
        glow(accent);
        setContentView(root);
        if (keep > 0) { ScrollView s = scroll; s.post(() -> s.scrollTo(0, keep)); }
        if (tab == 0 && Prefs.flag(this, "awake", false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        showStatus(); showPlayer();
    }

    private void glow(int color) {
        if (!Prefs.flag(this, "glow", true)) { root.setBackgroundColor(BG); return; }
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{color & 0x00FFFFFF | 0x70000000, color & 0x00FFFFFF | 0x18000000, 0});
        root.setBackground(new LayerDrawable(new Drawable[]{new ColorDrawable(BG), g}));
    }

    private void changed() {
        if (!Prefs.on(this)) stopService(new Intent(this, BoostService.class));
        else if (BoostService.instance != null) BoostService.instance.settingsChanged();
        else BoostService.start(this);
        BoostTile.refresh(this);
        showStatus();
    }

    private void showStatus() {
        boolean on = Prefs.on(this);
        if (power.isChecked() != on) { quiet = true; power.setChecked(on); quiet = false; }
        String s = !on ? "Off" : BoostService.instance == null ? "Starting…" : BoostService.instance.status();
        if (!s.contentEquals(status.getText())) status.setText(s);
    }


    private void playerPage(LinearLayout page) {
        hadAccess = PlayerListener.allowed(this);
        MediaController player = PlayerListener.current();
        hadPlayer = player != null;

        if (!hadAccess) {
            LinearLayout c = card(page);
            c.addView(text("Connect the player", 18, Color.WHITE));
            c.addView(text("Notification access is required to show the current song and control playback. Notifications are not read or stored.", 14, DIM));
            c.addView(button("Allow access", x -> {
                Intent i = Build.VERSION.SDK_INT >= 30
                    ? new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new ComponentName(this, PlayerListener.class).flattenToString())
                    : new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                open(i);
            }));
        }

        stage = new StageView(this);
        int style = Prefs.num(this, "style", 0);
        stage.look(accent, style, Prefs.flag(this, "spinCover", true), Prefs.flag(this, "pulse", true));
        page.addView(stage, new LinearLayout.LayoutParams(-1, dp(310)));
        stage.setRunning(resumed);

        title = text("", 21, Color.WHITE); title.setTypeface(Typeface.DEFAULT_BOLD);
        artist = text("", 15, DIM);
        for (TextView t : new TextView[]{title, artist}) {
            t.setGravity(Gravity.CENTER); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.MARQUEE); t.setSelected(true);
            page.addView(t, new LinearLayout.LayoutParams(-1, -2));
        }

        progress = bar(1000);
        progress.setContentDescription("Song position");
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) elapsed.setText(time(p * 1000L)); }
            @Override public void onStartTrackingTouch(SeekBar s) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                seeking = false;
                MediaController c = PlayerListener.current();
                if (c != null) c.getTransportControls().seekTo(s.getProgress() * 1000L);
            }
        });
        page.addView(progress);
        LinearLayout times = new LinearLayout(this);
        elapsed = text("0:00", 12, DIM); length = text("0:00", 12, DIM);
        times.setPadding(dp(12), 0, dp(12), 0);
        times.addView(elapsed, new LinearLayout.LayoutParams(0, -2, 1)); times.addView(length);
        page.addView(times);

        LinearLayout keys = new LinearLayout(this);
        keys.setGravity(Gravity.CENTER);
        keys.addView(key(R.drawable.ic_prev, "Previous song", 56, false, c -> c.getTransportControls().skipToPrevious()));
        play = key(R.drawable.ic_play, "Play", 72, true, c -> { if (PlayerListener.playing(c)) c.getTransportControls().pause(); else c.getTransportControls().play(); });
        keys.addView(play);
        keys.addView(key(R.drawable.ic_next, "Next song", 56, false, c -> c.getTransportControls().skipToNext()));
        page.addView(keys);

        if (!granted(Manifest.permission.RECORD_AUDIO) && style != 3) {
            LinearLayout c = card(page);
            c.addView(text("The visualizer requires the audio recording permission. The microphone is not used and nothing is stored.", 14, DIM));
            c.addView(button("Enable visualizer", x -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2)));
        }

        LinearLayout quick = card(page);
        soundSlider(quick, "Bass", "bass", "%");
        soundSlider(quick, "Volume", "volume", "%");
        HorizontalScrollView strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(this);
        chips.setPadding(0, dp(8), 0, 0);
        Sound now = Prefs.sound(this);
        for (Map.Entry<String, String> m : allMixes().entrySet()) chips.addView(chip(m.getKey(), Sound.parse(m.getValue()).equals(now), x -> useMix(m.getValue())));
        strip.addView(chips);
        quick.addView(strip);

        if (player != null) {
            LinearLayout row = column();
            row.addView(button("Always skip this artist", x -> blockCurrentArtist()));
            page.addView(row);
        }
        Intent launch = getPackageManager().getLaunchIntentForPackage(player != null ? player.getPackageName() : SPOTIFY);
        if (launch != null) page.addView(button("Open " + BoostService.label(this, player != null ? player.getPackageName() : SPOTIFY), x -> startActivity(launch)));
    }

    private void showPlayer() {
        if (stage == null || title == null) return;
        MediaController c = PlayerListener.current();
        if (hadAccess != PlayerListener.allowed(this) || hadPlayer != (c != null)) { build(); return; }
        MediaMetadata m = c == null ? null : c.getMetadata();
        PlaybackState s = c == null ? null : c.getPlaybackState();
        boolean playing = PlayerListener.playing(c);
        set(title, c == null ? "Nothing playing" : PlayerListener.text(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
        set(artist, c == null ? "Start playback in a music app" : PlayerListener.artist(m));

        long total = m == null ? 0 : m.getLong(MediaMetadata.METADATA_KEY_DURATION), at = 0;
        if (s != null) {
            at = s.getPosition();
            if (playing) at += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
            if (total > 0) at = Math.min(at, total);
        }
        progress.setEnabled(s != null && (s.getActions() & PlaybackState.ACTION_SEEK_TO) != 0);
        if (!seeking) { progress.setMax((int) Math.max(1, total / 1000)); progress.setProgress((int) (at / 1000)); set(elapsed, time(at)); }
        set(length, time(total));
        play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(playing ? "Pause" : "Play");

        Bitmap art = null;
        if (m != null) for (String k : new String[]{MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON})
            if (art == null) art = m.getBitmap(k);
        if (art != coverSeen) {
            boolean same = art != null && coverSeen != null && art.sameAs(coverSeen);
            coverSeen = art;
            if (!same) stage.setCover(art);
            if (!same && Prefs.flag(this, "matchCover", true) && art != null) {
                int color = vivid(art);
                stage.look(color, Prefs.num(this, "style", 0), Prefs.flag(this, "spinCover", true), Prefs.flag(this, "pulse", true));
                play.setBackground(round(color)); play.setColorFilter(onColor(color));
                glow(color);
            }
        }
        stage.setPlaying(playing);
        if (resumed && granted(Manifest.permission.RECORD_AUDIO) && playing)
            stage.listen(BoostService.instance != null ? BoostService.instance.sessionOf(c.getPackageName()) : 0);
    }
    private static void set(TextView t, String s) { if (!s.contentEquals(t.getText())) t.setText(s); }
    private static String time(long ms) { long s = Math.max(0, ms / 1000); return s / 60 + (s % 60 < 10 ? ":0" : ":") + s % 60; }

    private static int vivid(Bitmap art) {
        Bitmap small = Bitmap.createScaledBitmap(art, 16, 16, true);
        if (small.getConfig() == Bitmap.Config.HARDWARE) small = small.copy(Bitmap.Config.ARGB_8888, false);
        float r = 0, g = 0, b = 0, total = 0;
        float[] hsv = new float[3];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int c = small.getPixel(x, y);
            Color.colorToHSV(c, hsv);
            float w = hsv[1] * hsv[1] * hsv[2] + 0.001f;
            r += Color.red(c) * w; g += Color.green(c) * w; b += Color.blue(c) * w; total += w;
        }
        Color.colorToHSV(Color.rgb((int) (r / total), (int) (g / total), (int) (b / total)), hsv);
        hsv[1] = hsv[1] < 0.12f ? hsv[1] : Math.max(0.55f, hsv[1]);   // keep greyscale covers neutral
        hsv[2] = Math.max(0.9f, hsv[2]);
        return Color.HSVToColor(hsv);
    }

    private void blockCurrentArtist() {
        MediaController c = PlayerListener.current();
        String name = c == null ? "" : PlayerListener.artist(c.getMetadata()).split(",")[0].trim();
        if (name.isEmpty()) return;
        new AlertDialog.Builder(this).setTitle("Always skip " + name + "?")
            .setMessage("Songs by this artist are skipped automatically. This can be changed in Settings.")
            .setPositiveButton("Skip this artist", (d, w) -> { Prefs.change(this, "blocked", name, true); c.getTransportControls().skipToNext(); })
            .setNegativeButton("Cancel", null).show();
    }


    private void soundPage(LinearLayout page) {
        LinearLayout a = card(page);
        soundSlider(a, "Volume", "volume", "%");
        soundSlider(a, "Bass", "bass", "%");
        a.addView(text("Bass type", 14, DIM));
        choice(a, Curve.FLAVORS, Prefs.sound(this).get("flavor"), i -> putSound("flavor", i));

        LinearLayout b = card(page);
        b.addView(text("Tone", 18, Color.WHITE));
        soundSlider(b, "Vocal", "vocal", "%");
        soundSlider(b, "Power (compressor)", "power", "%");
        soundSlider(b, "Brightness", "bright", "%");
        soundSlider(b, "Muffle", "muffle", "%");

        LinearLayout c = card(page);
        c.addView(text("Space", 18, Color.WHITE));
        soundSlider(c, "Reverb", "reverb", "%");
        soundSlider(c, "8D audio", "spin", "%");
        soundSlider(c, "8D rotation time", "spinSec", " s");
        soundSlider(c, "Balance", "balance", "");
        c.addView(text("8D audio is intended for headphones. Reverb is not available in whole phone mode.", 13, DIM));

        LinearLayout e = card(page);
        e.addView(text("Equalizer", 18, Color.WHITE));
        e.addView(new EqView(this, Prefs.sound(this).eq(), accent, (i, v) -> putSound("b" + i, v)), new LinearLayout.LayoutParams(-1, dp(240)));
        e.addView(button("Reset equalizer", x -> { Sound s = Prefs.sound(this); for (int i = 0; i < 10; i++) s.set("b" + i, 0); Prefs.saveSound(this, s); changed(); build(); }));

        page.addView(button("Save as mix", x -> saveMix()));
        page.addView(button("Reset sound", x -> useMix("")));
    }
    private void putSound(String key, int v) { Prefs.get(this).edit().putInt(key, v).apply(); changed(); }


    private LinkedHashMap<String, String> allMixes() {
        LinkedHashMap<String, String> m = Prefs.ownMixes(this);
        for (String[] p : Prefs.MIXES) m.putIfAbsent(p[0], p[1]);
        return m;
    }
    private void useMix(String mix) { Prefs.saveSound(this, Sound.parse(mix)); changed(); build(); }

    private void mixesPage(LinearLayout page) {
        Map<String, String> own = Prefs.ownMixes(this);
        LinearLayout mine = card(page);
        mine.addView(text("Custom mixes", 18, Color.WHITE));
        mine.addView(text(own.isEmpty() ? "No saved mixes." : "Long press a mix to delete it.", 13, DIM));
        tiles(mine, own, true);
        mine.addView(button("Save current sound", x -> saveMix()));

        LinearLayout ready = card(page);
        ready.addView(text("Built-in mixes", 18, Color.WHITE));
        LinkedHashMap<String, String> m = new LinkedHashMap<>();
        for (String[] p : Prefs.MIXES) m.put(p[0], p[1]);
        tiles(ready, m, false);
    }

    private void tiles(LinearLayout parent, Map<String, String> mixes, boolean own) {
        Sound now = Prefs.sound(this);
        LinearLayout row = null;
        int n = 0;
        for (Map.Entry<String, String> m : mixes.entrySet()) {
            if (n++ % 2 == 0) { row = new LinearLayout(this); parent.addView(row); }
            TextView t = chip(m.getKey(), Sound.parse(m.getValue()).equals(now), x -> useMix(m.getValue()));
            t.setMinHeight(dp(64)); t.setTextSize(15);
            if (own) t.setOnLongClickListener(x -> {
                new AlertDialog.Builder(this).setTitle("Delete \"" + m.getKey() + "\"?")
                    .setPositiveButton("Delete", (d, w) -> { Map<String, String> all = Prefs.ownMixes(this); all.remove(m.getKey()); Prefs.saveOwnMixes(this, all); build(); })
                    .setNegativeButton("Cancel", null).show();
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(t, lp);
        }
        if (n % 2 == 1) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
    }

    private void saveMix() {
        ask("Mix name", "", name -> {
            Map<String, String> all = Prefs.ownMixes(this);
            Runnable save = () -> { all.put(name, Prefs.sound(this).toString()); Prefs.saveOwnMixes(this, all); tab = 2; build(); };
            if (!all.containsKey(name)) save.run();
            else new AlertDialog.Builder(this).setTitle("Replace \"" + name + "\"?").setPositiveButton("Replace", (d, w) -> save.run()).setNegativeButton("Cancel", null).show();
        });
    }


    private void settingsPage(LinearLayout page) {
        LinearLayout look = card(page);
        look.addView(text("Look", 18, Color.WHITE));
        LinearLayout colors = new LinearLayout(this);
        colors.setPadding(0, dp(12), 0, dp(8));
        for (int i = 0; i < COLORS.length; i++) {
            int n = i;
            View v = new View(this);
            GradientDrawable d = round(COLORS[i]);
            if (COLORS[i] == accent) d.setStroke(dp(3), Color.WHITE);
            v.setBackground(d); v.setContentDescription(COLOR_NAMES[i]);
            v.setOnClickListener(x -> { Prefs.get(this).edit().putInt("accent", n).apply(); build(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            colors.addView(v, lp);
        }
        look.addView(colors);
        flag(look, "Match player color to cover", "matchCover", true);
        flag(look, "Background glow", "glow", true);
        look.addView(text("Visualizer", 14, DIM));
        choice(look, StageView.STYLES, Prefs.num(this, "style", 0), i -> Prefs.get(this).edit().putInt("style", i).apply());
        flag(look, "Spinning cover", "spinCover", true);
        flag(look, "Pulse cover with bass", "pulse", true);
        flag(look, "Keep screen on in player", "awake", false);

        LinearLayout vol = card(page);
        vol.addView(text("Volume and limiter", 18, Color.WHITE));
        vol.addView(text("Maximum volume", 14, DIM));
        int[] caps = {200, 300, 500, 700};
        int cap = 3;
        for (int i = 0; i < caps.length; i++) if (caps[i] == Prefs.cap(this)) cap = i;
        choice(vol, new String[]{"200%", "300%", "500%", "700%"}, cap, i -> { Prefs.get(this).edit().putInt("cap", caps[i]).apply(); changed(); });
        flag(vol, "Limiter", "limiter", true);
        vol.addView(text("Limiter strength", 14, DIM));
        choice(vol, new String[]{"Soft", "Normal", "Hard"}, Prefs.num(this, "grip", 1), i -> { Prefs.get(this).edit().putInt("grip", i).apply(); changed(); });
        slider(vol, "Limiter ceiling", 1, 12, 1, v -> "-" + v + " dB", Prefs.num(this, "ceiling", 2), v -> { Prefs.get(this).edit().putInt("ceiling", v).apply(); changed(); });

        LinearLayout skip = card(page);
        skip.addView(text("Skipped artists", 18, Color.WHITE));
        skip.addView(text(PlayerListener.allowed(this) ? "Tap an artist to remove it." : "Requires notification access (see the Player page).", 13, DIM));
        for (String name : Prefs.names(this, "blocked")) skip.addView(button(name + "   ✕", x -> { Prefs.change(this, "blocked", name, false); build(); }));
        skip.addView(button("Add artist", x -> ask("Artist name", "", name -> { Prefs.change(this, "blocked", name, true); build(); })));

        LinearLayout apps = card(page);
        apps.addView(text("Apps", 18, Color.WHITE));
        if (Prefs.names(this, "apps").isEmpty()) apps.addView(text("Music apps are listed after their first playback.", 13, DIM));
        for (String pkg : Prefs.names(this, "apps"))
            toggle(apps, BoostService.label(this, pkg), 15, !Prefs.names(this, "excluded").contains(pkg), on -> { Prefs.change(this, "excluded", pkg, on == 0); changed(); });
        flag(apps, "Whole phone mode", "whole", false);
        apps.addView(text("Applies effects to all audio. For apps that do not connect automatically.", 13, DIM));

        LinearLayout phone = card(page);
        phone.addView(text("System", 18, Color.WHITE));
        flag(phone, "Start after reboot", "autostart", true);
        if (Build.VERSION.SDK_INT >= 33) phone.addView(button("Add quick settings tile", x -> addTile()));
        phone.addView(button("App info and battery settings", x -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));
        phone.addView(button("Mono audio (accessibility settings)", x -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));

        LinearLayout help = card(page);
        help.addView(text("Troubleshooting", 18, Color.WHITE));
        help.addView(text("If an app does not connect, force stop it and open it again while the booster is on. If it still does not connect, enable whole phone mode.\n\n"
            + "Effects apply only to audio played by this device, not to Spotify Connect or cast devices.\n\n"
            + "If notification access is shown as a restricted setting, open App info, tap the menu and select \"Allow restricted settings\".", 14, DIM));

        page.addView(button("Reset everything", x -> new AlertDialog.Builder(this).setTitle("Reset everything?")
            .setMessage("All mixes, skipped artists and settings will be deleted.")
            .setPositiveButton("Reset", (d, w) -> {
                Prefs.get(this).edit().clear().putBoolean("asked", true).commit();
                changed(); build();
            }).setNegativeButton("Cancel", null).show()));
        TextView about = text("Bass Booster 3.0", 12, DIM);
        about.setGravity(Gravity.CENTER); about.setPadding(0, dp(12), 0, 0);
        page.addView(about, new LinearLayout.LayoutParams(-1, -2));
    }

    @android.annotation.TargetApi(33)
    private void addTile() {
        getSystemService(StatusBarManager.class).requestAddTileService(new ComponentName(this, BoostTile.class), "Bass Booster",
            Icon.createWithResource(this, R.drawable.ic_note), getMainExecutor(),
            r -> { if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) Toast.makeText(this, "Tile already added", Toast.LENGTH_SHORT).show(); });
    }
    private void open(Intent i) {
        try { startActivity(i); } catch (ActivityNotFoundException e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
    }


    interface TextConsumer { void accept(String s); }
    interface PlayerAction { void run(MediaController c); }

    private void ask(String name, String value, TextConsumer done) {
        EditText e = new EditText(this);
        e.setText(value); e.setSingleLine(true); e.setHint(name);
        LinearLayout box = column();
        box.setPadding(dp(20), dp(8), dp(20), 0); box.addView(e);
        new AlertDialog.Builder(this).setTitle(name).setView(box)
            .setPositiveButton("Save", (d, w) -> { String s = e.getText().toString().trim(); if (!s.isEmpty()) done.accept(s); })
            .setNegativeButton("Cancel", null).show();
        e.requestFocus();
    }

    private void soundSlider(LinearLayout parent, String name, String key, String unit) {
        boolean volume = key.equals("volume");
        slider(parent, name, Sound.min(key), volume ? Prefs.cap(this) : Sound.max(key), volume ? 10 : 1, v -> v + unit, Prefs.sound(this).get(key), v -> putSound(key, v));
    }

    private void slider(LinearLayout parent, String name, int min, int max, int step, IntFunction<String> format, int start, IntConsumer set) {
        LinearLayout head = new LinearLayout(this);
        head.setPadding(0, dp(10), 0, 0);
        head.addView(text(name, 15, Color.WHITE), new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = text(format.apply(start), 15, accent);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(value);
        parent.addView(head);
        SeekBar s = bar((max - min) / step);
        s.setContentDescription(name);
        s.setProgress((start - min) / step);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int p, boolean user) {
                int v = min + p * step;
                value.setText(format.apply(v));
                if (user) set.accept(v);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        parent.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }
    private SeekBar bar(int max) {
        SeekBar s = new SeekBar(this);
        s.setMax(max); s.setPadding(dp(12), dp(10), dp(12), dp(10));
        s.setProgressTintList(ColorStateList.valueOf(accent)); s.setThumbTintList(ColorStateList.valueOf(accent));
        return s;
    }

    private void flag(LinearLayout parent, String name, String key, boolean def) {
        toggle(parent, name, 15, Prefs.flag(this, key, def), on -> {
            Prefs.get(this).edit().putBoolean(key, on == 1).apply();
            if (key.equals("glow")) glow(accent);
            changed();
        });
    }
    private Switch toggle(LinearLayout parent, String name, int sp, boolean on, IntConsumer set) {
        Switch s = new Switch(this);
        s.setText(name); s.setTextSize(sp); s.setTextColor(Color.WHITE); s.setMinHeight(dp(48)); s.setChecked(on);
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{accent, 0xFFB0A8B4}));
        s.setTrackTintList(new ColorStateList(states, new int[]{accent & 0x00FFFFFF | 0x80000000, 0xFF5A4A64}));
        s.setOnCheckedChangeListener((v, c) -> { if (!quiet) set.accept(c ? 1 : 0); });
        parent.addView(s, new LinearLayout.LayoutParams(-1, -2));
        return s;
    }

    private void choice(LinearLayout parent, String[] names, int active, IntConsumer set) {
        LinearLayout row = null;
        for (int i = 0; i < names.length; i++) {
            int n = i;
            if (i % (names.length > 4 ? 3 : 4) == 0) { row = new LinearLayout(this); parent.addView(row); }
            TextView t = chip(names[i], i == active, x -> { set.accept(n); build(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(3), dp(4), dp(3), dp(4));
            row.addView(t, lp);
        }
    }
    private TextView chip(String name, boolean active, View.OnClickListener click) {
        TextView t = text(name, 13, active ? onColor(accent) : Color.WHITE);
        t.setGravity(Gravity.CENTER); t.setMinHeight(dp(44)); t.setPadding(dp(12), dp(6), dp(12), dp(6)); t.setSelected(active);
        t.setBackground(pressable(active ? accent : BUTTON, dp(14)));
        t.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(0, 0, dp(8), 0);
        t.setLayoutParams(lp);
        return t;
    }
    private TextView button(String name, View.OnClickListener click) {
        TextView t = chip(name, false, click);
        t.setTextSize(14); t.setMinHeight(dp(48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(8), 0, 0);
        t.setLayoutParams(lp);
        return t;
    }
    private ImageButton key(int icon, String name, int size, boolean main, PlayerAction action) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(icon); b.setContentDescription(name);
        b.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER); b.setPadding(dp(16), dp(16), dp(16), dp(16));
        b.setBackground(main ? round(accent) : new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), null, null));
        b.setColorFilter(main ? onColor(accent) : Color.WHITE);
        b.setOnClickListener(x -> { MediaController c = PlayerListener.current(); if (c != null) action.run(c); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(size), dp(size));
        lp.setMargins(dp(14), dp(8), dp(14), dp(12));
        b.setLayoutParams(lp);
        return b;
    }
    private static int onColor(int c) { return Color.luminance(c) > 0.35 ? 0xFF120C14 : Color.WHITE; }
    private GradientDrawable round(int color) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(100)); return d; }
    private Drawable pressable(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(radius);
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), d, null);
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout l = column();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD); bg.setCornerRadius(dp(18));
        l.setBackground(bg);
        l.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        parent.addView(l, lp);
        return l;
    }
    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        return t;
    }
    private int dp(int d) { return Math.round(d * getResources().getDisplayMetrics().density); }
}
