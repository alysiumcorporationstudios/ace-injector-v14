package com.nusantara.injector.view;


import vpn.aceinjector.by.toxicdeemodder.R;
import android.content.Context;
import android.util.AttributeSet;

import androidx.preference.EditTextPreference;

/**
 * EditText preference that masks its value in the summary line.
 *
 * Null-safe like {@link SummaryEditTextPreference}: a null value during
 * inflation used to crash the settings screen.
 */
public class PasswordEditTextPreference extends EditTextPreference {

    private CharSequence mDefaultSummary;

    public PasswordEditTextPreference(Context context, AttributeSet attrs) {
        this(context, attrs, R.attr.editTextPreferenceStyle);
    }

    public PasswordEditTextPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mDefaultSummary = getSummary();
    }

    @Override
    public void setText(String text) {
        super.setText(text);
        setSummary(text);
    }

    @Override
    public void setSummary(CharSequence summary) {
        if (summary == null || summary.toString().isEmpty()) {
            super.setSummary(mDefaultSummary);
            return;
        }
        StringBuilder sb = new StringBuilder(summary.length());
        for (int i = 0; i < summary.length(); i++) {
            sb.append('*');
        }
        super.setSummary(sb.toString());
    }
}
