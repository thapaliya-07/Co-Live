package com.example.co_live.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import com.example.co_live.R;

/**
 * "Slide to pay": drag the thumb to the end to confirm. Letting go early springs it back, so a
 * payment never happens by accident. TalkBack and keyboard users activate it like a button.
 */
public class SwipeButton extends View {
    public interface OnConfirmListener {
        void onConfirm(SwipeButton button);
    }

    private static final long SHIMMER_PERIOD = 2800;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Matrix shimmerMatrix = new Matrix();
    private final Drawable arrow;
    private final Drawable check;
    private final float density;
    private final float padding;
    private final float flingVelocity;
    private final int primary;
    private final int onPrimary;
    private final int muted;
    private final int trackColor;

    private SwipeTracker tracker = new SwipeTracker(0, 0, 0);
    private CharSequence text = "";
    private CharSequence doneText = "";
    private OnConfirmListener listener;
    private VelocityTracker velocity;
    private ValueAnimator settle;
    private LinearGradient shimmer;
    private float offset;
    private float downX;
    private float downOffset;
    private boolean dragging;
    private boolean done;
    private boolean visible;

    public SwipeButton(Context context) {
        this(context, null);
    }

    public SwipeButton(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        padding = 4 * density;
        flingVelocity = 1000 * density;
        primary = ContextCompat.getColor(context, R.color.colive_primary);
        onPrimary = ContextCompat.getColor(context, R.color.colive_on_primary);
        muted = ContextCompat.getColor(context, R.color.colive_on_surface_variant);
        trackColor = ContextCompat.getColor(context, R.color.colive_card);
        arrow = ContextCompat.getDrawable(context, R.drawable.ic_arrow_forward).mutate();
        check = ContextCompat.getDrawable(context, R.drawable.ic_check).mutate();

        track.setColor(trackColor);
        progressFill.setColor(primary);
        label.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15,
                getResources().getDisplayMetrics()));
        label.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(ResourcesCompat.getFont(context, R.font.inter_semibold));
        setClickable(true);
        setFocusable(true);
        setMinimumHeight((int) (64 * density));
    }

    public void setText(CharSequence text, CharSequence doneText) {
        this.text = text == null ? "" : text;
        this.doneText = doneText == null ? "" : doneText;
        setContentDescription(this.text);
        invalidate();
    }

    public void setOnConfirmListener(OnConfirmListener listener) {
        this.listener = listener;
    }

    public boolean isDone() {
        return done;
    }

    /** Slides the thumb home again, e.g. when the payment could not be sent. */
    public void reset() {
        done = false;
        setContentDescription(text);
        animateTo(0f, null);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.5f);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int height = resolveSize((int) (64 * density), heightMeasureSpec);
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec), height);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float thumbSize = h - 2 * padding;
        tracker = new SwipeTracker(w, thumbSize, padding);
        offset = done ? tracker.maxOffset() : tracker.clamp(offset);
        shimmer = new LinearGradient(0, 0, w, 0, new int[] {muted, muted, trackColor, muted, muted},
                new float[] {0f, 0.4f, 0.5f, 0.6f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        visible = isVisible;
        if (isVisible) postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float radius = h / 2f;
        float progress = tracker.progress(offset);

        rect.set(0, 0, w, h);
        track.setColor(done ? primary : trackColor);
        canvas.drawRoundRect(rect, radius, radius, track);
        if (!done) {
            // A soft wash follows the thumb so the distance left is obvious.
            progressFill.setAlpha((int) (36 + 40 * progress));
            rect.set(0, 0, offset + h, h);
            canvas.drawRoundRect(rect, radius, radius, progressFill);
        }

        CharSequence shown = done ? doneText : text;
        if (!TextUtils.isEmpty(shown)) {
            float alpha = done ? 1f : SwipeTracker.labelAlpha(progress);
            boolean animate = !done && !dragging && visible && Motion.enabled(getContext()) && shimmer != null;
            if (done) {
                label.setShader(null);
                label.setColor(onPrimary);
            } else if (animate) {
                float t = (SystemClock.uptimeMillis() % SHIMMER_PERIOD) / (float) SHIMMER_PERIOD;
                shimmerMatrix.setTranslate((t * 2f - 1f) * w, 0);
                shimmer.setLocalMatrix(shimmerMatrix);
                label.setShader(shimmer);
            } else {
                label.setShader(null);
                label.setColor(muted);
            }
            label.setAlpha((int) (255 * alpha));
            float textX = done ? w / 2f : (w + h) / 2f;
            float baseline = h / 2f - (label.descent() + label.ascent()) / 2f;
            String clipped = TextUtils.ellipsize(shown, label, w - h - 2 * padding,
                    TextUtils.TruncateAt.END).toString();
            canvas.drawText(clipped, textX, baseline, label);
            if (animate) postInvalidateOnAnimation();
        }

        float thumbSize = h - 2 * padding;
        float cx = padding + offset + thumbSize / 2f;
        float cy = h / 2f;
        thumb.setColor(done ? onPrimary : primary);
        canvas.drawCircle(cx, cy, thumbSize / 2f, thumb);
        Drawable icon = done ? check : arrow;
        int half = (int) (12 * density);
        icon.setTint(done ? primary : onPrimary);
        icon.setBounds((int) cx - half, (int) cy - half, (int) cx + half, (int) cy + half);
        icon.draw(canvas);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || done) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                float thumbEnd = padding + offset + getHeight();
                if (event.getX() > thumbEnd) {
                    // A tap on the track can't pay; the thumb peeks forward to show it slides.
                    nudge();
                    return false;
                }
                if (settle != null) settle.cancel();
                dragging = true;
                downX = event.getX();
                downOffset = offset;
                velocity = VelocityTracker.obtain();
                velocity.addMovement(event);
                getParent().requestDisallowInterceptTouchEvent(true);
                setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                velocity.addMovement(event);
                float next = tracker.clamp(downOffset + event.getX() - downX);
                if (tracker.crossedCommitLine(offset, next)) Motion.tick(this);
                offset = next;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return false;
                dragging = false;
                setPressed(false);
                float vx = 0;
                if (velocity != null) {
                    velocity.addMovement(event);
                    velocity.computeCurrentVelocity(1000);
                    vx = velocity.getXVelocity();
                    velocity.recycle();
                    velocity = null;
                }
                boolean commit = event.getActionMasked() == MotionEvent.ACTION_UP
                        && tracker.shouldCommit(offset, vx, flingVelocity);
                if (commit) confirm();
                else animateTo(0f, null);
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    /** TalkBack's double tap and the keyboard's Enter land here: they confirm in one step. */
    @Override
    public boolean performClick() {
        super.performClick();
        if (isEnabled() && !done && !dragging) confirm();
        return true;
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return Button.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setText(done ? doneText : text);
    }

    private void confirm() {
        done = true;
        setContentDescription(doneText);
        Motion.confirm(this);
        animateTo(tracker.maxOffset(), () -> {
            if (listener != null) listener.onConfirm(this);
        });
        announceForAccessibility(doneText);
    }

    private void nudge() {
        if (dragging || (settle != null && settle.isRunning()) || !Motion.enabled(getContext())) return;
        settle = ValueAnimator.ofFloat(0f, 28 * density, 0f);
        settle.setDuration(520);
        settle.setInterpolator(new DecelerateInterpolator());
        settle.addUpdateListener(a -> {
            offset = (float) a.getAnimatedValue();
            invalidate();
        });
        settle.start();
    }

    private void animateTo(float target, @Nullable Runnable then) {
        if (settle != null) settle.cancel();
        if (!Motion.enabled(getContext()) || offset == target) {
            offset = target;
            invalidate();
            if (then != null) then.run();
            return;
        }
        settle = ValueAnimator.ofFloat(offset, target);
        settle.setDuration(Motion.SETTLE);
        settle.setInterpolator(new DecelerateInterpolator(2f));
        settle.addUpdateListener(a -> {
            offset = (float) a.getAnimatedValue();
            invalidate();
        });
        if (then != null) {
            settle.addListener(new android.animation.AnimatorListenerAdapter() {
                private boolean cancelled;

                @Override
                public void onAnimationCancel(android.animation.Animator animation) {
                    cancelled = true;
                }

                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    if (!cancelled) then.run();
                }
            });
        }
        settle.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (settle != null) settle.cancel();
        super.onDetachedFromWindow();
    }
}
