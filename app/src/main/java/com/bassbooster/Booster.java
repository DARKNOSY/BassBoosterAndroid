package com.bassbooster;

import android.annotation.TargetApi;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.BassBoost;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.EnvironmentalReverb;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Build;
import android.util.Log;

/** Audio effects attached to one session. Session 0 is the global output mix. */
abstract class Booster {
    private static final int PRIORITY = 1000;

    static final class Limit {
        final boolean on; final float ceilingDb, ratio;
        Limit(boolean on, float ceilingDb, float ratio) { this.on = on; this.ceilingDb = ceilingDb; this.ratio = ratio; }
    }

    private final int session;
    private EnvironmentalReverb reverb;
    private boolean reverbRefused;
    Booster(int session) { this.session = session; }

    /** Throws RuntimeException if the audio system rejects the effect. */
    final void apply(Sound s, Limit limit) { applyMain(s, limit); applyReverb(s.get("reverb")); }
    final void release() { releaseMain(); if (reverb != null) reverb.release(); }

    abstract void applyMain(Sound s, Limit limit);
    abstract void releaseMain();
    /** Sets the left and right input gain in dB. */
    void setSides(float left, float right) {}
    boolean reverbRefused() { return reverbRefused; }

    private void applyReverb(int amount) {
        if (amount == 0 || session == 0) {   // insert reverb is not supported on session 0
            if (reverb != null) { reverb.release(); reverb = null; }
            return;
        }
        if (reverbRefused) return;
        try {
            if (reverb == null) reverb = new EnvironmentalReverb(PRIORITY, session);
            reverb.setDecayTime(900 + amount * 26);
            reverb.setDecayHFRatio((short) 700);
            reverb.setDiffusion((short) 1000);
            reverb.setDensity((short) 1000);
            reverb.setRoomLevel((short) (-2200 + amount * 20));
            reverb.setReverbLevel((short) (-600 + amount * 6));
            enable(reverb);
        } catch (RuntimeException e) {
            Log.w("Bass", "Reverb refused on " + session, e);
            if (reverb != null) { reverb.release(); reverb = null; }
            reverbRefused = true;
        }
    }

    /** Returns null if the device does not allow effects on the session. */
    static Booster create(int session, boolean allowLegacy) {
        if (Build.VERSION.SDK_INT >= 28) {
            try { return new Modern(session); } catch (RuntimeException e) { Log.w("Bass", "DynamicsProcessing unavailable on " + session, e); }
        }
        if (allowLegacy) try { return new Legacy(session); } catch (RuntimeException e) { Log.w("Bass", "No effects on " + session, e); }
        return null;
    }

    private static void enable(AudioEffect fx) {
        int r = fx.setEnabled(true);
        if (r != AudioEffect.SUCCESS) throw new IllegalStateException("setEnabled returned " + r);
    }

    /** API 28+: input gain, equalizer, compressor and limiter. */
    @TargetApi(28)
    private static final class Modern extends Booster {
        private final DynamicsProcessing dp;

        Modern(int session) {
            super(session);
            DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, true, Curve.CUTOFFS.length, true, 1, false, 0, true)
                .setPreferredFrameDuration(50)   // ms; long enough to resolve low frequencies
                .build();
            dp = new DynamicsProcessing(PRIORITY, session, cfg);
        }

        @Override void applyMain(Sound s, Limit limit) {
            DynamicsProcessing.Eq bands = new DynamicsProcessing.Eq(true, true, Curve.CUTOFFS.length);
            for (int i = 0; i < Curve.CUTOFFS.length; i++)
                bands.setBand(i, new DynamicsProcessing.EqBand(true, Curve.CUTOFFS[i], Curve.gainDb(Curve.bandCentre(i), s)));
            dp.setPreEqAllChannelsTo(bands);
            float p = s.get("power") / 100f;
            // Kept enabled because some devices reject a disabled band; ratio 1 with 0 dB gain is neutral.
            DynamicsProcessing.Mbc mbc = new DynamicsProcessing.Mbc(true, true, 1);
            mbc.setBand(0, new DynamicsProcessing.MbcBand(true, 20000, 8, 150, 1 + 3 * p, -26, 8, -90, 1, 0, 9 * p));
            dp.setMbcAllChannelsTo(mbc);
            dp.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(true, limit.on, 0, 1f, 80f, limit.ratio, limit.ceilingDb, 0f));
            enable(dp);
        }
        @Override void setSides(float left, float right) {
            int n = dp.getChannelCount();
            for (int c = 0; c < n; c++) dp.setInputGainbyChannel(c, n == 1 ? Math.max(left, right) : c % 2 == 0 ? left : right);
        }
        @Override void releaseMain() { dp.release(); }
    }

    private static final class Legacy extends Booster {
        private Equalizer equalizer; private BassBoost bassBoost; private LoudnessEnhancer loudness;

        Legacy(int session) {
            super(session);
            try { equalizer = new Equalizer(PRIORITY, session); }
            catch (RuntimeException e) { bassBoost = new BassBoost(PRIORITY, session); }
            try { loudness = new LoudnessEnhancer(session); } catch (RuntimeException e) { Log.w("Bass", "No loudness effect", e); }
        }

        @Override void applyMain(Sound s, Limit limit) {
            if (equalizer != null) {
                short[] range = equalizer.getBandLevelRange();
                for (short b = 0; b < equalizer.getNumberOfBands(); b++) {
                    int mb = Math.round(100 * Curve.gainDb(equalizer.getCenterFreq(b) / 1000.0, s));
                    equalizer.setBandLevel(b, (short) Math.max(range[0], Math.min(range[1], mb)));
                }
                enable(equalizer);
            } else {
                bassBoost.setStrength((short) (s.get("bass") * 10));
                enable(bassBoost);
            }
            if (loudness != null) { loudness.setTargetGain(Math.max(0, Math.round(100 * Curve.volumeDb(s.get("volume"))))); enable(loudness); }
        }
        @Override void releaseMain() {
            for (AudioEffect e : new AudioEffect[]{equalizer, bassBoost, loudness}) if (e != null) e.release();
        }
    }
}
