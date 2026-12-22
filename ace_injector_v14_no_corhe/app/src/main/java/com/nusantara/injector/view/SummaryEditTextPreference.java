package com.nusantara.injector.view;


import vpn.aceinjector.by.toxicdeemodder.R;
import android.content.Context;
import android.util.AttributeSet;

import androidx.preference.EditTextPreference;

/**
 * EditText preference that mirrors its value into the summary line.
 *
 * The summary setters are null-safe on purpose: during inflation the preference
 * framework calls setText() with a null value whenever no value has been stored
 * yet and the XML declares no defaultValue. Calling summary.toString() there
 * threw a NullPointerException and took the whole settings screen down.
 */
public class SummaryEditTextPreference extends EditTextPreference {

    private CharSequence mDefaultSummary;

    public SummaryEditTextPreference(Context context, AttributeSet attrs) {
        this(context, attrs, R.attr.editTextPreferenceStyle);
    }

    public SummaryEditTextPreference(Context context, AttributeSet attrs, int defStyleAttr) {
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
        if (summary == null || summary.toString().trim().isEmpty()) {
            super.setSummary(mDefaultSummary);
        } else {
            super.setSummary(summary);
        }
    }
}
