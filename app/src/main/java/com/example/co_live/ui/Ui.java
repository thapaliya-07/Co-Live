package com.example.co_live.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.co_live.R;
import com.example.co_live.chore.ChoreScheduler;
import com.example.co_live.model.Chore;
import com.example.co_live.model.Roommate;
import java.text.DateFormat;
import java.util.Date;

/** Small view helpers shared by the tabs, so every screen looks and behaves the same. */
public final class Ui {
    private static final int[] AVATAR_TINTS = {
            R.color.avatar_1, R.color.avatar_2, R.color.avatar_3, R.color.avatar_4, R.color.avatar_5
    };

    private Ui() {
    }

    /** Keeps content clear of the status bar and camera cutout while drawing edge to edge. */
    public static void padForStatusBar(View view) {
        int top = view.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(v.getPaddingLeft(), top + bars.top, v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
    }

    /** A soft circle with the roommate's initial; the same person always gets the same tint. */
    public static void bindAvatar(TextView avatar, Roommate roommate, String fallbackUid) {
        String uid = roommate != null ? roommate.getUserId() : fallbackUid;
        avatar.setText(roommate != null ? roommate.getInitial() : "?");
        int tint = AVATAR_TINTS[Math.abs((uid == null ? "" : uid).hashCode() % AVATAR_TINTS.length)];
        Context context = avatar.getContext();
        avatar.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(context, tint)));
        avatar.setTextColor(ContextCompat.getColor(context, R.color.avatar_ink));
    }

    public static String dueLabel(Context context, Chore chore, Date now) {
        if (chore.getDueDate() == null) return "";
        switch (ChoreScheduler.classify(chore.getDueDate(), now)) {
            case OVERDUE: return context.getString(R.string.due_overdue);
            case TODAY: return context.getString(R.string.due_today);
            case TOMORROW: return context.getString(R.string.due_tomorrow);
            case THIS_WEEK: return context.getString(R.string.due_on,
                    android.text.format.DateFormat.format("EEEE", chore.getDueDate()));
            default: return context.getString(R.string.due_on,
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(chore.getDueDate()));
        }
    }

    public static String frequencyLabel(Context context, String frequency) {
        if (ChoreScheduler.DAILY.equals(frequency)) return context.getString(R.string.frequency_daily);
        if (ChoreScheduler.WEEKLY.equals(frequency)) return context.getString(R.string.frequency_weekly);
        if (ChoreScheduler.MONTHLY.equals(frequency)) return context.getString(R.string.frequency_monthly);
        return context.getString(R.string.frequency_once);
    }

    public static String pointsLabel(Context context, int points) {
        return context.getResources().getQuantityString(R.plurals.points, points, points);
    }

    public static void confirmTap(View view) {
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
    }

    /** Fades a view in or out instead of popping, for calm state changes. */
    public static void fade(View view, boolean visible) {
        view.animate().cancel();
        if (visible) {
            if (view.getVisibility() != View.VISIBLE) {
                view.setAlpha(0f);
                view.setVisibility(View.VISIBLE);
            }
            view.animate().alpha(1f).setDuration(180).start();
        } else if (view.getVisibility() == View.VISIBLE) {
            view.animate().alpha(0f).setDuration(120).withEndAction(() -> {
                view.setVisibility(View.GONE);
                view.setAlpha(1f);
            }).start();
        }
    }
}
