// SPDX-License-Identifier: Apache-2.0
package me.sandai.gestures;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.biometrics.BiometricStateListener;
import android.hardware.display.AmbientDisplayConfiguration;
import android.hardware.fingerprint.FingerprintManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;

import com.android.server.SystemService;

/** Keep touch gestures and the Xiaomi special-reporting pickup sensor in sync with Settings. */
public final class WakeGestureService extends SystemService implements SensorEventListener {
    private Handler mHandler;
    private TouchFeature mTouch;
    private PowerManager mPower;
    private PowerManager.WakeLock mProximityLock;
    private SensorManager mSensors;
    private Sensor mPickup;
    private Sensor mProximity;
    private AmbientDisplayConfiguration mAmbient;
    private int mUser;
    private boolean mListening;
    private boolean mCheckingProximity;
    private final Runnable mTimeout = this::stopProximityCheck;

    public WakeGestureService(Context context) {
        super(context);
    }

    @Override
    public void onStart() {
        Context context = getContext();
        HandlerThread thread = new HandlerThread("WakeGestures");
        thread.start();
        mHandler = new Handler(thread.getLooper());
        mTouch = new TouchFeature(mHandler);
        mPower = context.getSystemService(PowerManager.class);
        mProximityLock = mPower.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WakeGestures:prox");
        mProximityLock.setReferenceCounted(false);
        mSensors = context.getSystemService(SensorManager.class);
        mPickup = findPickupSensor();
        mProximity = mSensors.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        mAmbient = new AmbientDisplayConfiguration(context);
        mUser = ActivityManager.getCurrentUser();

        context.getSystemService(FingerprintManager.class).registerBiometricStateListener(
                new BiometricStateListener() {
                    @Override
                    public void onStateChanged(int state) {
                        mHandler.post(() -> mTouch.setFingerprintActive(state != STATE_IDLE));
                    }
                });

        ContentObserver observer = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                refresh();
            }
        };
        for (String key : new String[] {Settings.Secure.DOUBLE_TAP_TO_WAKE,
                Settings.Secure.DOZE_PICK_UP_GESTURE}) {
            context.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor(key), false, observer, UserHandle.USER_ALL);
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                refresh();
            }
        }, filter, null, mHandler);
        mHandler.post(this::refresh);
    }

    @Override
    public void onUserSwitching(TargetUser from, TargetUser to) {
        mHandler.post(() -> {
            stopProximityCheck();
            mUser = to.getUserIdentifier();
            refresh();
        });
    }

    private Sensor findPickupSensor() {
        // SystemUI already handles the standard one-shot sensor. The stock HAL exposes
        // two special-reporting variants; use the wake-up one like Lineage's HalProxy.
        if (mSensors.getDefaultSensor(Sensor.TYPE_PICK_UP_GESTURE) != null) return null;
        for (Sensor sensor : mSensors.getSensorList(Sensor.TYPE_ALL)) {
            if (!sensor.isWakeUpSensor()
                    || sensor.getReportingMode() != Sensor.REPORTING_MODE_SPECIAL_TRIGGER) continue;
            String type = sensor.getStringType();
            if ("xiaomi.sensor.pickup".equals(type) || "xiaomi pick up sensor".equals(type)) {
                return sensor;
            }
        }
        return null;
    }

    private void refresh() {
        mTouch.setDoubleTap(Settings.Secure.getIntForUser(getContext().getContentResolver(),
                Settings.Secure.DOUBLE_TAP_TO_WAKE, 0, mUser) != 0);
        boolean listen = mPickup != null && mProximity != null && !mPower.isInteractive()
                && mAmbient.pickupGestureEnabled(mUser);
        if (listen == mListening) return;
        if (listen) {
            mListening = mSensors.registerListener(this, mPickup,
                    SensorManager.SENSOR_DELAY_NORMAL, mHandler);
        } else {
            stopProximityCheck();
            mSensors.unregisterListener(this, mPickup);
            mListening = false;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!mListening || event.values.length == 0 || mPower.isInteractive()) return;
        if (event.sensor == mPickup) {
            if (event.values[0] != 1f || mCheckingProximity) return;
            // Sample on lift only. An absent/late reading must not wake the phone in a pocket.
            mProximityLock.acquire(1000);
            mCheckingProximity = mSensors.registerListener(this, mProximity,
                    SensorManager.SENSOR_DELAY_NORMAL, mHandler);
            if (mCheckingProximity) mHandler.postDelayed(mTimeout, 400);
            else mProximityLock.release();
        } else if (event.sensor == mProximity && mCheckingProximity) {
            boolean far = event.values[0] >= Math.min(5f, mProximity.getMaximumRange());
            stopProximityCheck();
            if (!far || !mAmbient.pickupGestureEnabled(mUser)) return;
            if (mAmbient.pickupGestureAmbient(mUser)) {
                getContext().sendBroadcastAsUser(new Intent("com.android.systemui.doze.pulse")
                        .setPackage("com.android.systemui"), UserHandle.of(mUser));
            } else {
                mPower.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_GESTURE,
                        "WakeGestures:pickup");
            }
        }
    }

    private void stopProximityCheck() {
        if (!mCheckingProximity) return;
        mCheckingProximity = false;
        mHandler.removeCallbacks(mTimeout);
        mSensors.unregisterListener(this, mProximity);
        mProximityLock.release();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
