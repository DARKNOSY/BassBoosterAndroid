package com.bassbooster;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class BoostTile extends TileService {
    static void refresh(Context c) { requestListeningState(c, new ComponentName(c, BoostTile.class)); }

    @Override public void onStartListening() { show(); }

    @Override public void onClick() {
        boolean on = !Prefs.on(this);
        Prefs.get(this).edit().putBoolean("on", on).apply();
        if (!on) stopService(new Intent(this, BoostService.class));
        else if (!BoostService.start(this)) openApp();   // background start was denied
        show();
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private void openApp() {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 2, i, PendingIntent.FLAG_IMMUTABLE));
        else startActivityAndCollapse(i);
    }

    private void show() {
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(Prefs.on(this) ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.updateTile();
    }
}
