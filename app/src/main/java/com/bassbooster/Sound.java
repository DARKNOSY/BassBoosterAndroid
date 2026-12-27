package com.bassbooster;

import java.util.Arrays;
import java.util.List;

/** A complete set of mixer values. */
final class Sound {
    static final List<String> KEYS = Arrays.asList("volume", "bass", "flavor", "vocal", "power", "bright", "muffle",
        "reverb", "spin", "spinSec", "balance", "b0", "b1", "b2", "b3", "b4", "b5", "b6", "b7", "b8", "b9");
    private static final int[] MIN = {10, 0, 0, 0, 0, 0, 0, 0, 0, 3, -100, -12, -12, -12, -12, -12, -12, -12, -12, -12, -12};
    private static final int[] MAX = {700, 100, 5, 100, 100, 100, 100, 100, 100, 20, 100, 12, 12, 12, 12, 12, 12, 12, 12, 12, 12};
    private static final int[] DEFAULT = {100, 0, 0, 0, 0, 0, 0, 0, 0, 8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};

    private final int[] v = DEFAULT.clone();

    static int min(String k) { return MIN[KEYS.indexOf(k)]; }
    static int max(String k) { return MAX[KEYS.indexOf(k)]; }
    static int def(String k) { return DEFAULT[KEYS.indexOf(k)]; }
    int get(String k) { return v[KEYS.indexOf(k)]; }
    Sound set(String k, int value) { int i = KEYS.indexOf(k); if (i >= 0) v[i] = Math.max(MIN[i], Math.min(MAX[i], value)); return this; }
    int[] eq() { return Arrays.copyOfRange(v, KEYS.indexOf("b0"), v.length); }

    /** Parses "bass=60,volume=130". Missing keys use their default value. */
    static Sound parse(String text) {
        Sound s = new Sound();
        for (String part : text.split(",")) {
            int e = part.indexOf('=');
            if (e > 0) try { s.set(part.substring(0, e).trim(), Integer.parseInt(part.substring(e + 1).trim())); } catch (NumberFormatException ignored) {}
        }
        return s;
    }
    @Override public String toString() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length; i++) if (v[i] != DEFAULT[i]) b.append(b.length() > 0 ? "," : "").append(KEYS.get(i)).append('=').append(v[i]);
        return b.toString();
    }
    @Override public boolean equals(Object o) { return o instanceof Sound && Arrays.equals(v, ((Sound) o).v); }
    @Override public int hashCode() { return Arrays.hashCode(v); }
}
