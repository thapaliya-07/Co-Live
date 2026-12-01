package com.example.co_live.auth;

import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.co_live.R;
import com.example.co_live.ui.Motion;
import com.example.co_live.ui.WaveView;

/**
 * The shared frame of the opening screens: pine hero under the status bar, a drifting wave, the
 * light card, and one coordinated entrance (logo, then title, then the card and its rows).
 */
public final class AuthScreen {
    private AuthScreen() {
    }

    /**
     * @param animateLogo false when the logo arrives through a shared-element transition instead.
     */
    public static void setUp(AppCompatActivity activity, Bundle savedInstanceState, boolean animateLogo) {
        EdgeToEdge.enable(activity);
        // White status bar icons on the pine hero, in light and dark mode.
        WindowCompat.getInsetsController(activity.getWindow(), activity.getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        View hero = activity.findViewById(R.id.authHero);
        View sheet = activity.findViewById(R.id.authSheet);
        int heroTop = hero.getPaddingTop();
        int sheetBottom = sheet.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(activity.findViewById(R.id.authRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, 0, bars.right, 0);
            hero.setPadding(hero.getPaddingLeft(), heroTop + bars.top, hero.getPaddingRight(), hero.getPaddingBottom());
            sheet.setPadding(sheet.getPaddingLeft(), sheet.getPaddingTop(), sheet.getPaddingRight(),
                    sheetBottom + Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        WaveView wave = activity.findViewById(R.id.authWave);
        wave.setColor(ContextCompat.getColor(activity, R.color.colive_on_hero_variant));
        wave.setIntensity(0.7f);

        if (savedInstanceState != null) return;
        View logo = activity.findViewById(R.id.authLogo);
        if (animateLogo) Motion.pop(logo, 0);
        ViewGroup heroContent = activity.findViewById(R.id.authHeroContent);
        for (int i = 0; i < heroContent.getChildCount(); i++) {
            View child = heroContent.getChildAt(i);
            if (child != logo && !(child instanceof ViewGroup && ((ViewGroup) child).indexOfChild(logo) >= 0)) {
                Motion.rise(child, 80 + i * Motion.STAGGER);
            }
        }
        Motion.sheetUp(sheet, (ViewGroup) sheet, 140);
    }

    /** Makes {@code linkText} inside {@code template} a tappable link that runs {@code open}. */
    public static void link(TextView view, int template, int linkText, Runnable open) {
        String label = view.getContext().getString(linkText);
        String full = view.getContext().getString(template, label);
        SpannableString text = new SpannableString(full);
        int start = full.indexOf(label);
        int color = ContextCompat.getColor(view.getContext(), R.color.colive_primary);
        text.setSpan(new ClickableSpan() {
            @Override
            public void onClick(@NonNull View widget) {
                open.run();
            }

            @Override
            public void updateDrawState(@NonNull TextPaint paint) {
                paint.setColor(color);
                paint.setFakeBoldText(true);
                paint.setUnderlineText(false);
            }
        }, start, start + label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        view.setText(text);
        view.setMovementMethod(LinkMovementMethod.getInstance());
        view.setHighlightColor(0);
    }
}
