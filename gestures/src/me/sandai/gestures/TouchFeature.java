// SPDX-License-Identifier: Apache-2.0
package me.sandai.gestures;

import android.os.Handler;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Slog;

/** Primary display of the retained Xiaomi TouchFeature V1 service. Handler thread only. */
final class TouchFeature {
    private static final int FOD_ENABLE = 10;
    private static final int DOUBLE_TAP = 14;
    private static final int FOD_AUTH_STATE = 41;
    private final Handler mHandler;
    private final Runnable mRetry = this::apply;
    private IBinder mRemote;
    private boolean mFingerprint;
    private boolean mDoubleTap;
    private Boolean mAppliedFingerprint;
    private Boolean mAppliedDoubleTap;
    private int mRetryMs = 1000;

    TouchFeature(Handler handler) {
        mHandler = handler;
    }

    void setFingerprintActive(boolean active) {
        mFingerprint = active;
        apply();
    }

    void setDoubleTap(boolean enabled) {
        mDoubleTap = enabled;
        apply();
    }

    private void connect() throws RemoteException {
        IBinder remote = TouchModes.connect();
        remote.linkToDeath(() -> mHandler.post(() -> {
            if (mRemote != remote) return;
            mRemote = null;
            apply();
        }), 0);
        mRemote = remote;
        mAppliedFingerprint = null;
        mAppliedDoubleTap = null;
    }

    private void apply() {
        mHandler.removeCallbacks(mRetry);
        try {
            if (mRemote == null) connect();
            if (mAppliedFingerprint == null || mAppliedFingerprint != mFingerprint) {
                // The vendor daemon owns physical contact and the sensor. Only gate the panel.
                // Mode 41 is a command, not a readable mirror of the hardware state.
                mAppliedFingerprint = null;
                if (mFingerprint) {
                    setMode(FOD_ENABLE, true);
                    setMode(FOD_AUTH_STATE, true);
                } else {
                    setMode(FOD_AUTH_STATE, false);
                    setMode(FOD_ENABLE, false);
                }
                mAppliedFingerprint = mFingerprint;
            }
            if (mAppliedDoubleTap == null || mAppliedDoubleTap != mDoubleTap) {
                setMode(DOUBLE_TAP, mDoubleTap);
                mAppliedDoubleTap = mDoubleTap;
            }
            mRetryMs = 1000;
        } catch (RemoteException | RuntimeException e) {
            if (mRetryMs == 1000) Slog.w("WakeGestures", "Touch mode update failed", e);
            mHandler.postDelayed(mRetry, mRetryMs);
            mRetryMs = Math.min(30000, mRetryMs * 2);
        }
    }

    private void setMode(int mode, boolean enabled) throws RemoteException {
        TouchModes.set(mRemote, mode, enabled);
    }
}
