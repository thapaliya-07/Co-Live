package com.example.co_live;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;
import com.example.co_live.ui.Motion;
import com.google.android.material.button.MaterialButton;

/** First run: three short pages about what Co-Live does, then sign up or sign in. Shown once. */
public class WelcomeActivity extends AppCompatActivity {
    private static final String PREFS = "colive_prefs";
    private static final String SEEN = "welcome_seen";
    private static final int[][] PAGES = {
            {R.drawable.welcome_home, R.string.welcome_title_1, R.string.welcome_body_1},
            {R.drawable.welcome_chores, R.string.welcome_title_2, R.string.welcome_body_2},
            {R.drawable.welcome_bills, R.string.welcome_title_3, R.string.welcome_body_3},
    };

    private ViewPager2 pager;
    private LinearLayout dots;

    public static boolean seen(Context context) {
        return context.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(SEEN, false);
    }

    /** Also lets instrumented tests start on the sign-in screen. */
    public static void markSeen(Context context) {
        context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(SEEN, true).apply();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_welcome);
        View root = findViewById(R.id.welcomeRoot);
        int side = root.getPaddingStart();
        int bottom = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(side + bars.left, bars.top, side + bars.right, bottom + bars.bottom);
            return insets;
        });

        pager = findViewById(R.id.welcomePager);
        dots = findViewById(R.id.welcomeDots);
        pager.setAdapter(new PageAdapter());
        for (int i = 0; i < PAGES.length; i++) {
            View dot = new View(this);
            dot.setBackgroundResource(R.drawable.bg_pill);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(6), dp(6));
            params.setMarginStart(i == 0 ? 0 : dp(6));
            dots.addView(dot, params);
        }
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                showPage(position);
            }
        });

        findViewById(R.id.welcomeSkip).setOnClickListener(v -> go(PAGES.length - 1));
        findViewById(R.id.welcomeNext).setOnClickListener(v -> {
            int page = pager.getCurrentItem();
            if (page < PAGES.length - 1) go(page + 1);
            else finishWelcome(true);
        });
        findViewById(R.id.welcomeHaveAccount).setOnClickListener(v -> finishWelcome(false));
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (pager.getCurrentItem() > 0) {
                    go(pager.getCurrentItem() - 1);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
        showPage(0);
    }

    private void go(int page) {
        pager.setCurrentItem(page, Motion.enabled(this));
    }

    private void showPage(int position) {
        boolean last = position == PAGES.length - 1;
        ((MaterialButton) findViewById(R.id.welcomeNext)).setText(last ? R.string.welcome_get_started : R.string.welcome_continue);
        findViewById(R.id.welcomeSkip).setVisibility(last ? View.INVISIBLE : View.VISIBLE);
        pager.setContentDescription(getString(R.string.welcome_page, position + 1, PAGES.length));
        for (int i = 0; i < dots.getChildCount(); i++) {
            View dot = dots.getChildAt(i);
            boolean active = i == position;
            dot.setBackgroundTintList(ContextCompat.getColorStateList(this,
                    active ? R.color.colive_primary : R.color.colive_outline_variant));
            int width = dp(active ? 22 : 6);
            ViewGroup.LayoutParams params = dot.getLayoutParams();
            if (!Motion.enabled(this)) {
                params.width = width;
                dot.setLayoutParams(params);
                continue;
            }
            ValueAnimator grow = ValueAnimator.ofInt(params.width, width).setDuration(Motion.SHORT);
            grow.addUpdateListener(a -> {
                params.width = (int) a.getAnimatedValue();
                dot.setLayoutParams(params);
            });
            grow.start();
        }
    }

    /** Remembers the welcome was seen, then opens sign-up (with sign-in under it) or sign-in. */
    private void finishWelcome(boolean register) {
        markSeen(this);
        Intent login = new Intent(this, LoginActivity.class);
        if (register) startActivities(new Intent[] {login, new Intent(this, RegisterActivity.class)});
        else startActivity(login);
        finish();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class PageAdapter extends RecyclerView.Adapter<PageAdapter.Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_welcome_page, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.art.setImageResource(PAGES[position][0]);
            holder.title.setText(PAGES[position][1]);
            holder.body.setText(PAGES[position][2]);
        }

        @Override
        public int getItemCount() {
            return PAGES.length;
        }

        @Override
        public void onViewAttachedToWindow(@NonNull Holder holder) {
            // The picture floats gently, like it's resting on water.
            if (!Motion.enabled(WelcomeActivity.this)) return;
            holder.float_ = ObjectAnimator.ofFloat(holder.art, View.TRANSLATION_Y, 0f, -dp(6));
            holder.float_.setDuration(3000);
            holder.float_.setRepeatMode(ValueAnimator.REVERSE);
            holder.float_.setRepeatCount(ValueAnimator.INFINITE);
            holder.float_.start();
        }

        @Override
        public void onViewDetachedFromWindow(@NonNull Holder holder) {
            if (holder.float_ != null) holder.float_.cancel();
            holder.float_ = null;
            holder.art.setTranslationY(0f);
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ImageView art;
            final TextView title;
            final TextView body;
            ObjectAnimator float_;

            Holder(View view) {
                super(view);
                art = view.findViewById(R.id.welcomeArt);
                title = view.findViewById(R.id.welcomeTitle);
                body = view.findViewById(R.id.welcomeBody);
            }
        }
    }
}
