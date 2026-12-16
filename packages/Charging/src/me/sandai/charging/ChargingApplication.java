// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0
package me.sandai.charging;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Log;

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

    void setLimit(boolean enabled) throws RemoteException {
        MiChargeClient.setVote(MiChargeClient.LIMIT, enabled);
        worker.removeCallbacks(restore);
        if (!prefs.edit().putBoolean(LIMIT_KEY, enabled).commit()) {
            throw new RemoteException("Cannot save charge limit");
        }
    }

    // Only the limit survives a reboot. Bypass and sharing are session requests.
    private void restoreLimit() {
        if (!prefs.getBoolean(LIMIT_KEY, false)) return;
        try {
            MiChargeClient.setVote(MiChargeClient.LIMIT, true);
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "Cannot restore charge limit", e);
            worker.postDelayed(restore, 30000);
        }
    }

    private void checkReserve() {
        worker.removeCallbacks(protect);
        try {
            if (!MiChargeClient.canShare(this) && MiChargeClient.reverse()) {
                MiChargeClient.setReverse(this, false);
            }
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "Cannot check power sharing", e);
            worker.postDelayed(protect, 5000);
        }
    }
}
