package com.bassbooster;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.json.JSONException;
import org.json.JSONObject;

final class Prefs {
    static final String[][] MIXES = {
        {"Normal", ""},
        {"Deep Bass", "bass=65"},
        {"Drill / Rap", "bass=70,flavor=4,vocal=30,power=30"},
        {"NY Drill", "bass=85,flavor=4,vocal=20,power=45,bright=15"},
        {"Phonk", "bass=90,flavor=3,power=60,bright=25"},
        {"Chill", "bass=45,flavor=5,muffle=20,reverb=25"},
        {"8D Audio", "bass=35,spin=80,reverb=30"},
        {"Concert Hall", "bass=35,reverb=65"},
        {"Vocals", "vocal=75,power=25,bright=15"},
        {"Next Room", "bass=50,flavor=5,muffle=65,reverb=30"},
        {"Loud", "volume=180,power=50"},
        {"Earthquake", "bass=100,flavor=1,volume=150,power=30"},
    };

    static SharedPreferences get(Context c) {
        SharedPreferences p = c.getSharedPreferences("bass", Context.MODE_PRIVATE);
        if (p.contains("eq0")) {   // migrate the 5-band equalizer from version 2
            double[] hz = {60, 230, 910, 3600, 14000};
            SharedPreferences.Editor e = p.edit();
            for (int b = 0; b < Curve.EQ_HZ.length; b++) {
                double f = Math.max(hz[0], Math.min(hz[4], Curve.EQ_HZ[b]));
                int i = 1; while (i < 4 && f > hz[i]) i++;
                double t = Math.log(f / hz[i - 1]) / Math.log(hz[i] / hz[i - 1]);
                int lo = p.getInt("eq" + (i - 1), 0), hi = p.getInt("eq" + i, 0);
                e.putInt("b" + b, (int) Math.round(lo + t * (hi - lo)));
            }
            for (int i = 0; i < 5; i++) e.remove("eq" + i);
            e.commit();
        }
        return p;
    }
    static boolean flag(Context c, String key, boolean def) { return get(c).getBoolean(key, def); }
    static int num(Context c, String key, int def) { return get(c).getInt(key, def); }
    static boolean on(Context c) { return flag(c, "on", false); }
    static boolean wholePhone(Context c) { return flag(c, "whole", false); }
    static int cap(Context c) { return num(c, "cap", 700); }

    static Sound sound(Context c) {
        SharedPreferences p = get(c);
        Sound s = new Sound();
        for (String k : Sound.KEYS) s.set(k, p.getInt(k, k.equals("bass") ? 60 : Sound.def(k)));
        return s.set("volume", Math.min(cap(c), s.get("volume")));
    }
    static void saveSound(Context c, Sound s) {
        SharedPreferences.Editor e = get(c).edit();
        for (String k : Sound.KEYS) e.putInt(k, s.get(k));
        e.apply();
    }

    static LinkedHashMap<String, String> ownMixes(Context c) {
        LinkedHashMap<String, String> m = new LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(get(c).getString("mixes", "{}"));
            for (java.util.Iterator<String> i = o.keys(); i.hasNext(); ) { String k = i.next(); m.put(k, o.getString(k)); }
        } catch (JSONException ignored) {}
        return m;
    }
    static void saveOwnMixes(Context c, Map<String, String> m) { get(c).edit().putString("mixes", new JSONObject(m).toString()).apply(); }

    static Set<String> names(Context c, String key) { return new TreeSet<>(get(c).getStringSet(key, Collections.emptySet())); }
    static void change(Context c, String key, String name, boolean add) {
        Set<String> s = names(c, key);
        if (add ? s.add(name) : s.remove(name)) get(c).edit().putStringSet(key, s).apply();
    }

    // Sessions are broadcast only once, so they are stored until the next reboot.
    static void saveSessions(Context c, Map<Integer, String> m) {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<Integer, String> e : m.entrySet()) s.append(e.getKey()).append('|').append(e.getValue()).append('\n');
        get(c).edit().putString("sessions", s.toString()).putInt("boot", boot(c)).apply();
    }
    static LinkedHashMap<Integer, String> loadSessions(Context c) {
        LinkedHashMap<Integer, String> m = new LinkedHashMap<>();
        if (get(c).getInt("boot", -1) != boot(c)) return m;
        for (String line : get(c).getString("sessions", "").split("\n")) {
            int bar = line.indexOf('|');
            if (bar > 0) m.put(Integer.parseInt(line.substring(0, bar)), line.substring(bar + 1));
        }
        return m;
    }
    private static int boot(Context c) { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0); }
    private Prefs() {}
}
