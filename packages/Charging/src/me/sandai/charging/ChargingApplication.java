// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0
package me.sandai.charging;

import static me.sandai.charging.control.ChargingControls.Vote.LIMIT_80;
import static me.sandai.charging.control.MiChargeClient.CONTROLS;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.UserHandle;
import android.util.Log;

import java.io.IOException;

public final class ChargingApplication extends Application {
    static final String TAG = "XiaomiCharging";
    private static final String LIMIT_KEY = "limit80";
    private final Runnable restore = this::restoreLimit;
    private final Runnable protect = this::checkReserve;
    private SharedPreferences prefs;
    Handler worker;

    @Override public void onCreate() {
        super.onCreate();
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) return;
        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        worker = new Handler(thread.getLooper());
        prefs = getSharedPreferences("controls", MODE_PRIVATE);
        registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                checkReserve();
            }
        }, new IntentFilter(Intent.ACTION_BATTERY_CHANGED), null, worker);
        worker.post(restore);
    }

    void setLimit(boolean enabled) throws IOException {
        CONTROLS.setAndSaveVote(LIMIT_80, enabled, () -> saveLimit(enabled));
        worker.removeCallbacks(restore);
    }

    private boolean saveLimit(boolean enabled) {
        boolean previous = prefs.getBoolean(LIMIT_KEY, false);
        boolean saved = false;
        try {
            saved = prefs.edit().putBoolean(LIMIT_KEY, enabled).commit();
            return saved;
        } finally {
            // commit() changes the in-memory value even if the disk write fails.
            if (!saved) prefs.edit().putBoolean(LIMIT_KEY, previous).apply();
        }
    }

    // Only the limit survives a reboot. Bypass and sharing are session requests.
    private void restoreLimit() {
        try {
            if (prefs.getBoolean(LIMIT_KEY, false)) CONTROLS.setVote(LIMIT_80, true);
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Cannot restore charge limit", e);
            worker.postDelayed(restore, 30000);
        }
    }

    private void checkReserve() {
        worker.removeCallbacks(protect);
        try {
            if (!Boolean.TRUE.equals(WirelessSharing.canShare(this)) && WirelessSharing.isEnabled()) {
                WirelessSharing.setEnabled(this, false);
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Cannot check power sharing", e);
            worker.postDelayed(protect, 5000);
        }
    }
}
