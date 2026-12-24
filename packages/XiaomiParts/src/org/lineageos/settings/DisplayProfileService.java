// SPDX-License-Identifier: Apache-2.0
package org.lineageos.settings;

import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.Log;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.refreshrate.RefreshRateUtils;
import org.lineageos.settings.touch.TouchUtils;

public final class DisplayProfileService extends Service {
    private static final Uri FOREGROUND = Uri.parse("content://me.sandai.scheduling.foreground");
    private final HandlerThread thread = new HandlerThread("DisplayProfiles");
    private final TouchUtils touch = new TouchUtils();
    private Handler worker;
    private ContentObserver observer;
    private int retries;
    private final Runnable refresh = this::update;
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsChanged =
            (prefs, key) -> worker.post(refresh);

    @Override public void onCreate() {
        super.onCreate();
        thread.start();
        worker = new Handler(thread.getLooper());
        observer = new ContentObserver(worker) {
            @Override public void onChange(boolean selfChange) { update(); }
        };
        getContentResolver().registerContentObserver(FOREGROUND, false, observer);
        PreferenceManager.getDefaultSharedPreferences(this)
                .registerOnSharedPreferenceChangeListener(settingsChanged);
        getSharedPreferences(RefreshRateUtils.PREFS_NAME, MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(settingsChanged);
    }

    private void update() {
        worker.removeCallbacks(refresh);
        Bundle current = null;
        try {
            current = getContentResolver().call(FOREGROUND, "current", null, null);
        } catch (RuntimeException e) {
            Log.w("DisplayProfiles", "Foreground state unavailable", e);
        }
        boolean game = current != null && current.getBoolean("game");
        touch.updateGameMode(this, game);
        try {
            RefreshRateUtils.update(this, current == null ? null : current.getString("package"));
        } catch (RuntimeException e) {
            Log.w("DisplayProfiles", "Cannot update refresh rate", e);
        }
        if (current != null && (game || !touch.needsRelease())) retries = 0;
        else if (retries < 3) worker.postDelayed(refresh, 1000L << retries++);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        worker.post(refresh);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        getContentResolver().unregisterContentObserver(observer);
        PreferenceManager.getDefaultSharedPreferences(this)
                .unregisterOnSharedPreferenceChangeListener(settingsChanged);
        getSharedPreferences(RefreshRateUtils.PREFS_NAME, MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(settingsChanged);
        worker.removeCallbacksAndMessages(null);
        worker.post(() -> {
            touch.updateGameMode(this, false);
            RefreshRateUtils.update(this, null);
        });
        thread.quitSafely();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
