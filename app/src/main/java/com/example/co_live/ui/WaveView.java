package com.example.co_live.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.example.co_live.R;

/**
 * The slow wave behind the Home balance: two soft lines drifting at different speeds and gently
 * rising and falling. It only animates while it is on screen and animations are on; otherwise it
 * draws one still frame, so it costs nothing in the background.
 */
public class WaveView extends View {
    private static final long FRONT_PERIOD = 7000;
    private static final long BACK_PERIOD = 11000;
    private static final long BOB_PERIOD = 5000;

    private final Paint front = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path frontPath = new Path();
    private final Path backPath = new Path();
    private final Path fillPath = new Path();
    private final float density;
    private final long startedAt = SystemClock.uptimeMillis();
    private boolean visible;
    private float intensity = 1f;

    public WaveView(Context context) {
        this(context, null);
    }

    public WaveView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setColor(ContextCompat.getColor(context, R.color.colive_wave));
        front.setStyle(Paint.Style.STROKE);
        front.setStrokeCap(Paint.Cap.ROUND);
        front.setStrokeWidth(2.25f * density);
        back.setStyle(Paint.Style.STROKE);
        back.setStrokeWidth(2f * density);
        fill.setStyle(Paint.Style.FILL);
    }

    /** The wave takes the color of what the balance means: sage when square or owed, clay when I owe. */
    public void setColor(int color) {
        front.setColor(color);
        back.setColor(color);
        back.setAlpha(56);
        fill.setColor(color);
        fill.setAlpha(16);
        invalidate();
    }

    /** 0 is a flat line, 1 the full wave; a settled-up house gets a calmer sea. */
    public void setIntensity(float intensity) {
        this.intensity = Math.max(0f, Math.min(1f, intensity));
        invalidate();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        visible = isVisible;
        if (isVisible) postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width <= 0 || height <= 0) return;
        boolean animate = visible && Motion.enabled(getContext());
        long elapsed = animate ? SystemClock.uptimeMillis() - startedAt : 0;
        float step = 6 * density;
        float mid = height * 0.5f + 3 * density * intensity * (float) Math.sin(WaveMath.phaseAt(elapsed, BOB_PERIOD));

        // Wavelengths divide the width, so the loop is seamless at any screen size.
        trace(backPath, WaveMath.points(width, step, mid + 4 * density, 8 * density * intensity, width / 3f,
                1.4f - WaveMath.phaseAt(elapsed, BACK_PERIOD)));
        float[] points = WaveMath.points(width, step, mid, 12 * density * intensity, width / 2f,
                WaveMath.phaseAt(elapsed, FRONT_PERIOD));
        trace(frontPath, points);
        fillPath.set(frontPath);
        fillPath.lineTo(width, height);
        fillPath.lineTo(0, height);
        fillPath.close();

        canvas.drawPath(backPath, back);
        canvas.drawPath(fillPath, fill);
        canvas.drawPath(frontPath, front);
        if (animate) postInvalidateOnAnimation();
    }

    private static void trace(Path path, float[] points) {
        path.reset();
        for (int i = 0; i < points.length; i += 2) {
            if (i == 0) path.moveTo(points[i], points[i + 1]);
            else path.lineTo(points[i], points[i + 1]);
        }
    }
}
