// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0
package me.sandai.charging;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.UserHandle;
import android.util.Log;

import java.io.IOException;

import me.sandai.charging.control.ChargingControls;
import me.sandai.charging.control.ChargingControls.Vote;

public final class ChargingApplication extends Application {
    static final String TAG = "XiaomiCharging";
    private static final String LIMIT = "chargeLimit";
    private static final String QUIET = "wirelessQuiet";
    private final Runnable retryStop = this::stopSharing;
    private SharedPreferences prefs;
    Handler worker;
    // smart_chg reports the Endurance bit but not the requested percentage.
    int requestedLimit;

    @Override public void onCreate() {
        super.onCreate();
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) return;
        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        worker = new Handler(thread.getLooper());
        prefs = getSharedPreferences("controls", MODE_PRIVATE);
        registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                worker.removeCallbacks(retryStop);
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                if (!Boolean.TRUE.equals(WirelessSharing.canShare(level))) stopSharing();
            }
        }, new IntentFilter(Intent.ACTION_BATTERY_CHANGED), null, worker);
        worker.post(() -> {
            requestedLimit = savedLimit();
            if (requestedLimit < 100) restore(Vote.ENDURANCE, requestedLimit);
            if (prefs.getBoolean(QUIET, false)) restore(Vote.WIRELESS_QUIET, 0);
        });
    }

    private int savedLimit() {
        return prefs.getInt(LIMIT, prefs.getBoolean("limit80", false) ? 80 : 100);
    }

    void setLimit(int percent) throws IOException {
        ChargingControls.setVote(Vote.ENDURANCE, percent < 100, percent);
        requestedLimit = percent;
        worker.removeCallbacksAndMessages(Vote.ENDURANCE);

        int previous = savedLimit();
        SharedPreferences.Editor edit = prefs.edit().remove("limit80");
        if (!edit.putInt(LIMIT, percent).commit()) {
            // commit() changes the in-memory preference even if the disk write fails.
            edit.putInt(LIMIT, previous).apply();
            throw new IOException("Cannot save charge limit");
        }
    }

    void setQuiet(boolean enabled) throws IOException {
        ChargingControls.setAndSaveVote(Vote.WIRELESS_QUIET, enabled, () -> {
            worker.removeCallbacksAndMessages(Vote.WIRELESS_QUIET);
            boolean previous = prefs.getBoolean(QUIET, false);
            SharedPreferences.Editor edit = prefs.edit();
            if (edit.putBoolean(QUIET, enabled).commit()) return true;
            edit.putBoolean(QUIET, previous).apply();
            return false;
        });
    }

    private void restore(Vote vote, int value) {
        try {
            ChargingControls.setVote(vote, true, value);
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Cannot restore " + vote, e);
            if (e instanceof IOException) {
                worker.postDelayed(() -> restore(vote, value), vote, 30000);
            }
        }
    }

    private void stopSharing() {
        try {
            if (WirelessSharing.isEnabled()) WirelessSharing.setEnabled(this, false);
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Cannot stop power sharing", e);
            worker.postDelayed(retryStop, 5000);
        }
    }
}
