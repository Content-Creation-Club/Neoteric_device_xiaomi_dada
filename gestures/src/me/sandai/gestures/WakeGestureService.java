// SPDX-License-Identifier: Apache-2.0
package me.sandai.gestures;

import android.app.ActivityManager;
import android.content.Context;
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
import android.provider.Settings;

import com.android.server.SystemService;

import me.sandai.wake.GestureDevice;
import me.sandai.wake.WakeGestures;

/** Keep touch gestures and the Xiaomi special-reporting pickup sensor in sync with Settings. */
public final class WakeGestureService extends SystemService implements GestureDevice {
    private static final int PROXIMITY_TIMEOUT_MS = 400;

    private Handler mHandler;
    private TouchFeature mTouch;
    private WakeGestures mGestures;
    private PowerManager.WakeLock mProximityLock;
    private SensorManager mSensors;
    private Sensor mProximity;
    private AmbientDisplayConfiguration mAmbient;
    private ProximityCheck mCheck;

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
        mProximityLock = context.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WakeGestures:prox");
        mProximityLock.setReferenceCounted(false);
        mSensors = context.getSystemService(SensorManager.class);
        mProximity = mSensors.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        mAmbient = new AmbientDisplayConfiguration(context);
        mGestures = new WakeGestures(context, mHandler, this,
                mProximity == null ? null : findPickupSensor(), "WakeGestures:pickup");
        mHandler.post(() -> mGestures.start(ActivityManager.getCurrentUser(),
                Settings.Secure.DOZE_PICK_UP_GESTURE));

        context.getSystemService(FingerprintManager.class).registerBiometricStateListener(
                new BiometricStateListener() {
                    @Override
                    public void onStateChanged(int state) {
                        mHandler.post(() -> mTouch.setFingerprintActive(state != STATE_IDLE));
                    }
                });
    }

    @Override
    public void onUserSwitching(TargetUser from, TargetUser to) {
        mHandler.post(() -> mGestures.switchUser(to.getUserIdentifier()));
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

    @Override
    public boolean setDoubleTap(boolean enabled) {
        mTouch.setDoubleTap(enabled);
        return true; // TouchFeature retains the request and retries across HAL restarts.
    }

    @Override
    public boolean pickupEnabled(int userId) {
        return mAmbient.pickupGestureEnabled(userId);
    }

    @Override
    public boolean pulseOnPickup(int userId) {
        return mAmbient.pickupGestureAmbient(userId);
    }

    @Override
    public void checkPocket(Runnable onClear) {
        if (mCheck != null) return;
        mProximityLock.acquire(1000);
        ProximityCheck check = new ProximityCheck(onClear);
        if (!mSensors.registerListener(check, mProximity,
                SensorManager.SENSOR_DELAY_NORMAL, mHandler)) {
            mProximityLock.release();
            return;
        }
        mCheck = check;
        mHandler.postDelayed(check, PROXIMITY_TIMEOUT_MS);
    }

    @Override
    public void cancelPocketCheck() {
        ProximityCheck check = mCheck;
        if (check == null) return;
        mCheck = null;
        mHandler.removeCallbacks(check);
        mSensors.unregisterListener(check, mProximity);
        mProximityLock.release();
    }

    private final class ProximityCheck implements SensorEventListener, Runnable {
        private final long mStarted = SystemClock.elapsedRealtimeNanos();
        private final Runnable mOnClear;

        ProximityCheck(Runnable onClear) {
            mOnClear = onClear;
        }

        @Override
        public void run() {
            if (mCheck == this) cancelPocketCheck();
        }

        @Override
        public void onSensorChanged(SensorEvent event) {
            // An active on-change sensor replays its current value with its original timestamp.
            // Match the listener and bound delivery time, not the age of that value.
            if (mCheck != this || event.sensor != mProximity || event.values.length == 0) return;
            boolean timely = SystemClock.elapsedRealtimeNanos() - mStarted
                    < PROXIMITY_TIMEOUT_MS * 1_000_000L;
            boolean far = event.values[0] >= Math.min(5f, mProximity.getMaximumRange());
            cancelPocketCheck();
            if (timely && far) mOnClear.run();
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    }
}
