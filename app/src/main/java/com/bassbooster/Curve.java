package com.bassbooster;

/** Frequency response and gain calculations. Has no Android dependencies. */
final class Curve {
    static final int[] EQ_HZ = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    static final String[] FLAVORS = {"Classic", "Sub", "Punch", "Rumble", "808", "Warm"};
    /** Upper edge of each processing band in Hz. */
    static final float[] CUTOFFS = {30, 45, 60, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1000,
        1400, 2000, 2800, 4000, 5600, 8000, 11000, 16000, 24000};

    private static double shelf(double hz, double corner, double order) { return 1 / (1 + Math.pow(hz / corner, order)); }
    private static double bell(double hz, double centre, double octaves) {
        double d = Math.log(hz / centre) / Math.log(2) / octaves;
        return Math.exp(-d * d / 2);
    }

    static double bassDb(double hz, int percent, int flavor) {
        double shape;
        switch (flavor) {
            case 1: /* Sub */ shape = 1.1 * shelf(hz, 65, 5); break;
            case 2: /* Punch */ shape = bell(hz, 95, 0.6); break;
            case 3: /* Rumble */ shape = 0.9 * shelf(hz, 45, 4) + 0.5 * bell(hz, 70, 0.7); break;
            case 4: /* 808 */ shape = 1.1 * bell(hz, 50, 0.7) + 0.2 * bell(hz, 140, 0.6); break;
            case 5: /* Warm */ shape = 0.65 * shelf(hz, 220, 2.5); break;
            default: shape = shelf(hz, 110, 4);
        }
        return 18.0 * percent / 100 * shape;
    }

    /** Equalizer gain, interpolated linearly over log frequency. */
    static double eqDb(double hz, int[] eq) {
        if (hz <= EQ_HZ[0]) return eq[0];
        for (int i = 1; i < EQ_HZ.length; i++) {
            if (hz <= EQ_HZ[i]) {
                double t = Math.log(hz / EQ_HZ[i - 1]) / Math.log((double) EQ_HZ[i] / EQ_HZ[i - 1]);
                return eq[i - 1] + t * (eq[i] - eq[i - 1]);
            }
        }
        return eq[eq.length - 1];
    }

    static float gainDb(double hz, Sound s) {
        double g = bassDb(hz, s.get("bass"), s.get("flavor")) + eqDb(hz, s.eq());
        g += 0.08 * s.get("vocal") * bell(hz, 2000, 1.1);
        g += 0.10 * s.get("bright") * (1 - shelf(hz, 5000, 3));
        double m = s.get("muffle") / 100.0;
        g -= 36 * m * (1 - shelf(hz, 9000 * Math.pow(500.0 / 9000, m), 2.5));
        return (float) Math.max(-48, Math.min(30, g));
    }

    static float bandCentre(int band) { return (float) Math.sqrt((band == 0 ? 20 : CUTOFFS[band - 1]) * CUTOFFS[band]); }
    static float volumeDb(int percent) { return (float) (20 * Math.log10(Math.max(1, percent) / 100.0)); }

    /** Left and right gain in dB for a position from -1 (left) to 1 (right). */
    static float[] panDb(double pan) {
        double a = (Math.max(-1, Math.min(1, pan)) + 1) * Math.PI / 4;
        double l = Math.cos(a) * Math.sqrt(2), r = Math.sin(a) * Math.sqrt(2);
        return new float[]{(float) (20 * Math.log10(Math.max(0.06, l))), (float) (20 * Math.log10(Math.max(0.06, r)))};
    }
    private Curve() {}
}
