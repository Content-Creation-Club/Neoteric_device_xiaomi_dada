/*
 * Copyright (C) 2020 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.lineageos.settings.thermal;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import org.lineageos.settings.refreshrate.RefreshRateUtils;
import org.lineageos.settings.touch.TouchUtils;
import org.lineageos.settings.utils.ForegroundAppTracker;

public class ThermalService extends Service {
    private final HandlerThread thread = new HandlerThread("AppProfiles");
    private ThermalUtils thermal;
    private ForegroundAppTracker tracker;
    private final TouchUtils touch = new TouchUtils();
    private Handler worker;
    private final Runnable retryRelease = () -> release();

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            tracker.schedule();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        thread.start();
        thermal = new ThermalUtils(this);
        worker = new Handler(thread.getLooper());
        tracker = new ForegroundAppTracker(this, worker, this::update);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_USER_SWITCHED);
        filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        registerReceiver(receiver, filter);
        tracker.start();
    }

    private void release() {
        thermal.apply(ThermalUtils.AUTO);
        touch.updateGameMode(this, false);
    }

    private void update(String pkg) {
        worker.removeCallbacks(retryRelease);
        int scene = thermal.resolve(pkg);
        thermal.apply(scene);
        touch.updateGameMode(this, scene == ThermalUtils.GAME);
        if (scene == ThermalUtils.AUTO && (thermal.needsRelease() || touch.needsRelease())) {
            worker.postDelayed(retryRelease, 1000);
        }
        try {
            RefreshRateUtils.update(this, pkg);
        } catch (RuntimeException e) {
            Log.w("ThermalService", "Cannot update refresh rate", e);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        tracker.schedule();
        return START_STICKY;
    }

    @Override public void onDestroy() {
        unregisterReceiver(receiver);
        tracker.stop();
        thread.quitSafely();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
