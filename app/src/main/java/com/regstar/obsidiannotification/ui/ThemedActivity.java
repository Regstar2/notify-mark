package com.regstar.obsidiannotification.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import com.regstar.obsidiannotification.prefs.ThemePreferences;

/** Framework activities need a resource override before Android 12. */
abstract class ThemedActivity extends Activity {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return;
        String mode = ThemePreferences.getThemeMode(base);
        if (ThemePreferences.MODE_SYSTEM.equals(mode)) return;
        Configuration override = new Configuration();
        override.uiMode = ThemePreferences.MODE_DARK.equals(mode)
                ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        applyOverrideConfiguration(override);
    }
}
