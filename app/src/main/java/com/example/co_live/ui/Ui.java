package com.example.co_live.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.co_live.R;
import com.example.co_live.chore.ChoreScheduler;
import com.example.co_live.data.BillSplitter;
import com.example.co_live.model.Chore;
import com.example.co_live.model.Roommate;
import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;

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

    public static String money(long cents) {
        return cents < 0 ? "-" + BillSplitter.format(-cents) : BillSplitter.format(cents);
    }

    /** Bill due dates are stored as UTC midnight (from the date picker), so read them in UTC. */
    public static String utcDay(Date date) {
        if (date == null) return "";
        DateFormat format = DateFormat.getDateInstance(DateFormat.MEDIUM);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(date);
    }

    /** True when a UTC-midnight due date is before today's date here. */
    public static boolean utcDayPassed(Date date, Date now) {
        if (date == null) return false;
        Calendar today = Calendar.getInstance();
        today.setTime(now);
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH));
        return date.getTime() < utc.getTimeInMillis();
    }

    /** "Just now", "5 min. ago", "Yesterday": how long ago something was posted. */
    public static CharSequence timeAgo(Context context, Date date, Date now) {
        if (date == null || now.getTime() - date.getTime() < DateUtils.MINUTE_IN_MILLIS) {
            return context.getString(R.string.just_now);
        }
        return DateUtils.getRelativeTimeSpanString(date.getTime(), now.getTime(),
                DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE);
    }

    /** First name of a roommate, "You" for me, or a neutral word for someone who has left. */
    public static String who(Context context, HouseholdState state, String uid) {
        if (uid != null && uid.equals(state.myUid)) return context.getString(R.string.chore_you);
        Roommate roommate = state.roommate(uid);
        return roommate != null ? roommate.getFirstName() : context.getString(R.string.former_roommate);
    }

    public static void confirmTap(View view) {
        Motion.confirm(view);
    }

    /** Fades a view in (rising a little) or out instead of popping, for calm state changes. */
    public static void fade(View view, boolean visible) {
        view.animate().cancel();
        if (!Motion.enabled(view.getContext())) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            view.setVisibility(visible ? View.VISIBLE : View.GONE);
            return;
        }
        if (visible) {
            if (view.getVisibility() != View.VISIBLE) {
                view.setAlpha(0f);
                view.setTranslationY(8 * view.getResources().getDisplayMetrics().density);
                view.setVisibility(View.VISIBLE);
            }
            view.animate().alpha(1f).translationY(0f).setDuration(Motion.SETTLE)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        } else if (view.getVisibility() == View.VISIBLE) {
            view.animate().alpha(0f).setDuration(120).withEndAction(() -> {
                view.setVisibility(View.GONE);
                view.setAlpha(1f);
            }).start();
        }
    }
}
