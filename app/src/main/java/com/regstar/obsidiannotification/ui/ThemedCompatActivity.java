package com.regstar.obsidiannotification.ui;

import android.content.Context;
import android.os.Build;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import com.regstar.obsidiannotification.prefs.ThemePreferences;

abstract class ThemedCompatActivity extends AppCompatActivity {
    private String appliedMode;

    @Override
    protected void attachBaseContext(Context base) {
        appliedMode = ThemePreferences.getThemeMode(base);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            int mode = ThemePreferences.MODE_DARK.equals(appliedMode)
                    ? AppCompatDelegate.MODE_NIGHT_YES
                    : ThemePreferences.MODE_LIGHT.equals(appliedMode)
                    ? AppCompatDelegate.MODE_NIGHT_NO : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            getDelegate().setLocalNightMode(mode);
        }
        super.attachBaseContext(base);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                && !appliedMode.equals(ThemePreferences.getThemeMode(this))) {
            recreate();
        }
    }
}
