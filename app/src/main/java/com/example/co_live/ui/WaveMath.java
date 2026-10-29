package com.example.co_live.ui;

/** Sine math for the slow wave behind the Home balance. */
public final class WaveMath {
    private static final double TWO_PI = Math.PI * 2;

    private WaveMath() {
    }

    public static float y(float x, float mid, float amplitude, float wavelength, float phase) {
        return (float) (mid + amplitude * Math.sin(TWO_PI * x / wavelength + phase));
    }

    /** x,y pairs every {@code step} px from 0 to {@code width}, always ending on the right edge. */
    public static float[] points(float width, float step, float mid, float amplitude, float wavelength, float phase) {
        if (width <= 0f || step <= 0f) return new float[0];
        int steps = (int) Math.ceil(width / step);
        float[] out = new float[(steps + 1) * 2];
        for (int i = 0; i <= steps; i++) {
            float x = Math.min(width, i * step);
            out[i * 2] = x;
            out[i * 2 + 1] = y(x, mid, amplitude, wavelength, phase);
        }
        return out;
    }

    /** The phase after {@code elapsedMs}, looping once every {@code periodMs}. */
    public static float phaseAt(long elapsedMs, long periodMs) {
        return (float) (TWO_PI * (elapsedMs % periodMs) / periodMs);
    }
}
