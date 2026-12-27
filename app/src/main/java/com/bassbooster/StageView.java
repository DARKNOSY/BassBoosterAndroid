package com.bassbooster;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.audiofx.Visualizer;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;

/** Album cover with an audio visualizer. */
final class StageView extends View {
    static final String[] STYLES = {"Ring", "Bars", "Wave", "Cover"};
    private static final int BARS = 48;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), coverPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final float[] level = new float[BARS];
    private final byte[] fft = new byte[1024], wave = new byte[1024];
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Matrix matrix = new Matrix();
    private Visualizer visualizer;
    private int visualizerSession = -1;
    private Bitmap cover;
    private int accent, style;
    private boolean spinning, pulse, playing, running;
    private float angle, bass;
    private long last, lastRead;

    StageView(Context c) { super(c); setContentDescription("Album cover and visualizer"); }

    void look(int accent, int style, boolean spinning, boolean pulse) {
        this.accent = accent; this.style = style; this.spinning = spinning; this.pulse = pulse; invalidate();
    }
    void setCover(Bitmap b) {
        if (b == cover) return;
        cover = b;
        if (b != null && b.getConfig() == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false);
        coverPaint.setShader(b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        invalidate();
    }
    void setPlaying(boolean p) { if (playing != p) { playing = p; last = 0; invalidate(); } }

    /** Attaches the visualizer to an audio session. Requires RECORD_AUDIO. */
    void listen(int session) {
        if (visualizer != null && visualizerSession == session) return;
        stopListening();
        try {
            Visualizer v = new Visualizer(session);
            visualizer = v; visualizerSession = session;
            v.setEnabled(false);
            v.setCaptureSize(1024);
            v.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);
            v.setEnabled(true);
        } catch (RuntimeException e) { Log.w("Bass", "Visualizer refused on " + session, e); stopListening(); }
    }
    boolean listening() { return visualizer != null; }
    void stopListening() {
        if (visualizer != null) visualizer.release();
        visualizer = null; visualizerSession = -1;
        java.util.Arrays.fill(wave, (byte) -128);
    }
    void setRunning(boolean r) { running = r; last = 0; if (r) invalidate(); else stopListening(); }

    /** First FFT bin of a bar, from about 43 Hz to 14 kHz. */
    private static int bin(int bar) { return (int) (bar * 0.9 + Math.pow(290, bar / (double) BARS)); }

    private void read() {
        boolean ok = false;
        if (visualizer != null && playing) try {
            ok = visualizer.getFft(fft) == Visualizer.SUCCESS;
            if (style == 2) visualizer.getWaveForm(wave);
        } catch (RuntimeException e) { stopListening(); }
        for (int i = 0; i < BARS; i++) {
            float target = 0;
            if (ok) {
                int from = bin(i), to = Math.max(from + 1, bin(i + 1));
                for (int k = from; k < to && k < 511; k++) target = Math.max(target, (float) Math.hypot(fft[2 * k], fft[2 * k + 1]));
                double db = 20 * Math.log10(target / 128 + 1e-4) + i * 0.35;
                double v = Math.max(0, Math.min(1, (db + 34) / 38));
                target = (float) (v * v);
            }
            level[i] += (target - level[i]) * (target > level[i] ? 0.65f : 0.18f);
        }
        float b = (level[0] + level[1] + level[2]) / 3;
        bass += (b - bass) * 0.5f;
    }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        if (last != 0 && playing && spinning) angle = (angle + (now - last) * 0.018f) % 360;
        last = now;
        if (now - lastRead >= 30) { lastRead = now; read(); }

        float w = getWidth(), h = getHeight(), size = Math.min(w, h), cx = w / 2, dp = getResources().getDisplayMetrics().density;
        float grow = pulse ? 1 + 0.07f * bass : 1;
        paint.setColor(accent); paint.setStrokeCap(Paint.Cap.ROUND);
        if (style == 0) {
            float r = size * 0.31f * grow;
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3.2f * dp);
            for (int i = 0; i < BARS * 2; i++) {
                float v = level[i < BARS ? i : BARS * 2 - 1 - i];
                double a = Math.PI / 2 + Math.PI * (i + 0.5) / BARS;
                float x = (float) Math.cos(a), y = (float) Math.sin(a), in = r + 7 * dp, out = in + 1 + v * size * 0.15f;
                paint.setAlpha(110 + (int) (145 * v));
                c.drawLine(cx + x * in, h / 2 + y * in, cx + x * out, h / 2 + y * out, paint);
            }
            drawCover(c, cx, h / 2, r, true);
        } else if (style == 3) {
            drawCover(c, cx, h / 2, size * 0.45f * grow, spinning);
        } else {
            float r = size * 0.36f, base = h - 4 * dp;
            drawCover(c, cx, r * 1.07f + 2 * dp, r * grow, spinning);
            float left = cx - size * 0.48f, width = size * 0.96f, room = h - (r * 2.2f + 8 * dp);
            if (style == 1) {
                paint.setStyle(Paint.Style.FILL);
                float step = width / BARS;
                for (int i = 0; i < BARS; i++) {
                    paint.setAlpha(130 + (int) (125 * level[i]));
                    rect.set(left + i * step + step * 0.15f, base - 3 * dp - level[i] * (room - 3 * dp), left + (i + 1) * step - step * 0.15f, base);
                    c.drawRoundRect(rect, 2 * dp, 2 * dp, paint);
                }
            } else {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3 * dp); paint.setAlpha(255);
                path.rewind();
                for (int i = 0; i <= 128; i++) {
                    float v = ((wave[Math.min(1023, i * 8)] & 0xFF) - 128) / 128f * (playing ? 1 : 0);
                    float x = left + width * i / 128, y = base - room / 2 - v * room / 2;
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                c.drawPath(path, paint);
            }
        }
        paint.setAlpha(255);
        if (running && (playing || bass > 0.01f)) postInvalidateOnAnimation();
    }

    private void drawCover(Canvas c, float cx, float cy, float r, boolean round) {
        c.save();
        if (round) c.rotate(angle, cx, cy);
        if (cover != null && coverPaint.getShader() != null) {
            float scale = 2 * r / Math.min(cover.getWidth(), cover.getHeight());
            matrix.setScale(scale, scale);
            matrix.postTranslate(cx - cover.getWidth() * scale / 2, cy - cover.getHeight() * scale / 2);
            coverPaint.getShader().setLocalMatrix(matrix);
        } else coverPaint.setColor(0xFF322638);
        if (round) {
            c.drawCircle(cx, cy, r, coverPaint);
            if (spinning) {
                paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF120C14); c.drawCircle(cx, cy, r * 0.09f, paint);
                paint.setColor(accent);
            }
        } else { rect.set(cx - r, cy - r, cx + r, cy + r); c.drawRoundRect(rect, r * 0.12f, r * 0.12f, coverPaint); }
        c.restore();
    }

    @Override protected void onDetachedFromWindow() { stopListening(); super.onDetachedFromWindow(); }
}
