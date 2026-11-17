package com.example.co_live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.co_live.auth.Guidelines;
import com.example.co_live.ui.Motion;

/**
 * The Terms and Community Guidelines in plain words. Opened from sign-up it ends with "I agree",
 * which ticks the box back on the form; opened from log in it is read-only.
 */
public class GuidelinesActivity extends AppCompatActivity {
    private static final String EXTRA_ASK = "ask_agreement";
    private static final int[][] PROMISES = {
            {R.string.guidelines_1_title, R.string.guidelines_1_body},
            {R.string.guidelines_2_title, R.string.guidelines_2_body},
            {R.string.guidelines_3_title, R.string.guidelines_3_body},
            {R.string.guidelines_4_title, R.string.guidelines_4_body},
            {R.string.guidelines_5_title, R.string.guidelines_5_body},
    };
    private static final int[][] SECTIONS = {
            {R.string.terms_heading, R.string.terms_body},
            {R.string.privacy_heading, R.string.privacy_body},
    };

    public static Intent intent(Context context, boolean askForAgreement) {
        return new Intent(context, GuidelinesActivity.class).putExtra(EXTRA_ASK, askForAgreement);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_guidelines);
        View bar = findViewById(R.id.agreeBar);
        int barBottom = bar.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.guidelinesRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            boolean asking = bar.getVisibility() == View.VISIBLE;
            view.setPadding(bars.left, bars.top, bars.right, asking ? 0 : bars.bottom);
            bar.setPadding(bar.getPaddingLeft(), bar.getPaddingTop(), bar.getPaddingRight(), barBottom + bars.bottom);
            return insets;
        });

        ((TextView) findViewById(R.id.guidelinesVersion))
                .setText(getString(R.string.guidelines_version, Guidelines.CURRENT_VERSION));
        ViewGroup list = findViewById(R.id.guidelinesList);
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < PROMISES.length; i++) {
            list.addView(item(inflater, list, String.valueOf(i + 1), PROMISES[i]));
        }
        for (int[] section : SECTIONS) {
            View item = item(inflater, list, null, section);
            item.findViewById(R.id.guidelineNumber).setVisibility(View.GONE);
            list.addView(item);
        }

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        bar.setVisibility(getIntent().getBooleanExtra(EXTRA_ASK, false) ? View.VISIBLE : View.GONE);
        findViewById(R.id.agreeButton).setOnClickListener(v -> {
            Motion.confirm(v);
            setResult(Activity.RESULT_OK);
            finish();
        });
        if (savedInstanceState == null) Motion.stagger(list, 60);
    }

    private static View item(LayoutInflater inflater, ViewGroup parent, String number, int[] text) {
        View item = inflater.inflate(R.layout.item_guideline, parent, false);
        ((TextView) item.findViewById(R.id.guidelineNumber)).setText(number);
        ((TextView) item.findViewById(R.id.guidelineTitle)).setText(text[0]);
        ((TextView) item.findViewById(R.id.guidelineBody)).setText(text[1]);
        return item;
    }
}
