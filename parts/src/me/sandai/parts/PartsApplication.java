// SPDX-License-Identifier: Apache-2.0
package me.sandai.parts;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.UserHandle;
import android.util.Log;

public final class PartsApplication extends Application {
    static final String TAG = "XiaomiParts";
    Handler worker;
    SharedPreferences prefs;
    final Atmos atmos = new Atmos();
    Scenes scenes;

    @Override
    public void onCreate() {
        super.onCreate();
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) return;
        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        worker = new Handler(thread.getLooper());
        prefs = getSharedPreferences("controls", MODE_PRIVATE);
        scenes = new Scenes(this);
        worker.post(() -> {
            scenes.start();
            try {
                getSystemService(AudioManager.class).setAudioServerStateCallback(
                        worker::post, new AudioManager.AudioServerStateCallback() {
                            @Override public void onAudioServerDown() { atmos.release(); }
                            @Override public void onAudioServerUp() { atmos.restore(prefs); }
                        });
            } catch (RuntimeException e) {
                Log.w(TAG, "Audio server callback unavailable", e);
            }
            atmos.restore(prefs);
            Charging.watchBattery(this);
        });
    }

    public static final class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            PartsApplication app = (PartsApplication) context.getApplicationContext();
            if (app.worker == null) return;
            app.worker.post(() -> {
                app.scenes.refresh();
                app.atmos.restore(app.prefs);
                Charging.restore(app.prefs);
            });
        }
    }
}
