package com.regstar.obsidiannotification.ui.tiles;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.TileService;

import com.regstar.obsidiannotification.ui.AppLaunchIntents;

/**
 * Quick Settings tile that opens the main tasks screen.
 */
public final class TasksTileService extends TileService {
    @Override
    public void onClick() {
        super.onClick();
        Intent launchIntent = AppLaunchIntents.createOpenTasksIntent(this);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            PendingIntent pendingIntent = PendingIntent.getActivity(
                    this,
                    1,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            startActivityAndCollapse(pendingIntent);
        } else {
            launchBeforeAndroid14(launchIntent);
        }
    }

    // The PendingIntent overload is available only on API 34 and newer.
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private void launchBeforeAndroid14(Intent intent) {
        startActivityAndCollapse(intent);
    }
}
