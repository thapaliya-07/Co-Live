package com.example.co_live.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;
import com.example.co_live.R;

/**
 * Every animation in the app asks here first, so turning on "Remove animations" in Android's
 * accessibility settings makes the whole app still, not just the system parts.
 */
public final class Motion {
    public static final long PRESS = 120;
    public static final long SHORT = 200;
    public static final long SETTLE = 320;
    public static final long COUNT = 900;

    public interface Format {
        String format(long value);
    }

    private Motion() {
    }

    public static boolean enabled(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) return ValueAnimator.areAnimatorsEnabled();
        return Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
    }

    /**
     * Shows {@code value}, counting from whatever the view showed last. The first time a number
     * appears it counts up from zero; live changes after that glide from the old number.
     * TalkBack only ever hears the final number.
     */
    public static void countTo(TextView view, long value, Format format) {
        Object previous = view.getTag(R.id.tag_count_value);
        Object running = view.getTag(R.id.tag_count_animator);
        if (running instanceof ValueAnimator) ((ValueAnimator) running).cancel();
        String target = format.format(value);
        view.setTag(R.id.tag_count_value, value);
        view.setContentDescription(target);
        long from = previous instanceof Long ? (Long) previous : 0L;
        if (from == value || !enabled(view.getContext())) {
            view.setText(target);
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        // Linear here: CountUp does the easing, so the number lands exactly on the value.
        animator.setInterpolator(null);
        animator.setDuration(previous == null ? COUNT : COUNT / 2);
        animator.addUpdateListener(a -> view.setText(format.format(CountUp.valueAt(from, value, a.getAnimatedFraction()))));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                view.setText(target);
                view.setTag(R.id.tag_count_animator, null);
            }
        });
        view.setTag(R.id.tag_count_animator, animator);
        animator.start();
    }

    /** Content rises into place once, e.g. a card the first time a screen has data. */
    public static void rise(View view, long delay) {
        if (!enabled(view.getContext())) return;
        float distance = 12 * view.getResources().getDisplayMetrics().density;
        view.setAlpha(0f);
        view.setTranslationY(distance);
        view.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(SETTLE)
                .setInterpolator(new DecelerateInterpolator(2f)).start();
    }

    /** A light tick, e.g. when a swipe passes the point where letting go will act. */
    public static void tick(View view) {
        view.performHapticFeedback(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1
                ? HapticFeedbackConstants.TEXT_HANDLE_MOVE : HapticFeedbackConstants.CLOCK_TICK);
    }

    /** A firmer tap when something is done: a payment sent, a chore finished. */
    public static void confirm(View view) {
        view.performHapticFeedback(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.CONTEXT_CLICK);
    }
}
