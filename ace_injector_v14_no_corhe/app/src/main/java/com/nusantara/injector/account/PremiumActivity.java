package com.nusantara.injector.account;

import android.os.Bundle;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Premium details: benefits, plan status and the code purchase contacts.
 * Built on the activity_premium.xml layout.
 */
public class PremiumActivity extends androidx.appcompat.app.AppCompatActivity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        com.nusantara.injector.util.FontSetting.apply(this);
        ThemeBars.apply(this);
        setContentView(R.layout.activity_premium);

        findViewById(R.id.premium_back).setOnClickListener(v -> finish());

        TextView stateView = findViewById(R.id.premium_state);
        if (AccountManager.isPremium(this)) {
            stateView.setText(PremiumGate.expiryLabel(this));
        } else {
            stateView.setText(AccountManager.isAuthenticated(this)
                    ? R.string.ace_plan_free : R.string.ace_redeem_guest_note);
        }

        findViewById(R.id.premium_whatsapp).setOnClickListener(v ->
                PremiumGate.openWhatsApp(this));
        findViewById(R.id.premium_email).setOnClickListener(v ->
                PremiumGate.openEmail(this));
    }
}
