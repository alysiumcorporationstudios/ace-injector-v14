package com.nusantara.injector.view;

import android.widget.NumberPicker;
import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;
import android.view.ViewGroup;
import android.view.Gravity;
import android.view.View;
import android.content.res.TypedArray;
import androidx.preference.DialogPreference;
import androidx.preference.PreferenceViewHolder;
import androidx.preference.PreferenceDialogFragmentCompat;

public class NumberPickerPreference extends PreferenceDialogFragmentCompat {

    // allowed range
    public static final int MAX_VALUE = 100;
    public static final int MIN_VALUE = 0;
    // enable or disable the 'circular behavior'
    public static final boolean WRAP_SELECTOR_WHEEL = true; 
	
    private NumberPicker picker;
    private int value;

	@Override
	public void onDialogClosed(boolean p1)
	{
		// TODO: Implement this method
	}

   
}
