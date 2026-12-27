package com.bassbooster;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.audiofx.AudioEffect;

/** Receives audio session broadcasts and restarts the service after a reboot or update. */
public class SessionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(a) || AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION.equals(a))
            BoostService.remember(c, i);
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) && !Prefs.flag(c, "autostart", true)) return;
        if (BoostService.instance == null && Prefs.on(c)) BoostService.start(c);
    }
}
