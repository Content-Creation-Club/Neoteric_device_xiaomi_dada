// SPDX-License-Identifier: Apache-2.0
package me.sandai.gestures;

import static me.sandai.touchfeature.TouchPanel.DOUBLE_TAP;
import static me.sandai.touchfeature.TouchPanel.FOD_AUTH_STATE;
import static me.sandai.touchfeature.TouchPanel.FOD_ENABLE;

import android.os.Handler;
import android.os.RemoteException;
import android.util.Slog;

import me.sandai.touchfeature.TouchClient;
import me.sandai.touchfeature.TouchPanel;

/** Replay fingerprint and double-tap requests on the gesture worker after a HAL restart. */
final class TouchFeature {
    private final Handler mHandler;
    private final TouchClient mClient;
    private final Runnable mRetry = this::apply;
    private boolean mFingerprint;
    private boolean mDoubleTap;
    private Boolean mAppliedFingerprint;
    private Boolean mAppliedDoubleTap;
    private int mRetryMs = 1000;

    TouchFeature(Handler handler) {
        mHandler = handler;
        mClient = new TouchClient(handler, () -> {
            mAppliedFingerprint = null;
            mAppliedDoubleTap = null;
            apply();
        });
    }

    void setFingerprintActive(boolean active) {
        mFingerprint = active;
        apply();
    }

    void setDoubleTap(boolean enabled) {
        mDoubleTap = enabled;
        apply();
    }

    private void apply() {
        mHandler.removeCallbacks(mRetry);
        try {
            TouchPanel panel = mClient.panel();
            if (mAppliedFingerprint == null || mAppliedFingerprint != mFingerprint) {
                // The vendor daemon owns physical contact and the sensor. Only gate the panel.
                // Mode 41 is a command, not a readable mirror of the hardware state.
                mAppliedFingerprint = null;
                if (mFingerprint) {
                    setMode(panel, FOD_ENABLE, true);
                    setMode(panel, FOD_AUTH_STATE, true);
                } else {
                    setMode(panel, FOD_AUTH_STATE, false);
                    setMode(panel, FOD_ENABLE, false);
                }
                mAppliedFingerprint = mFingerprint;
            }
            if (mAppliedDoubleTap == null || mAppliedDoubleTap != mDoubleTap) {
                mAppliedDoubleTap = null;
                setMode(panel, DOUBLE_TAP, mDoubleTap);
                mAppliedDoubleTap = mDoubleTap;
            }
            mRetryMs = 1000;
        } catch (RemoteException | RuntimeException e) {
            if (mRetryMs == 1000) Slog.w("WakeGestures", "Touch mode update failed", e);
            mHandler.postDelayed(mRetry, mRetryMs);
            mRetryMs = Math.min(30000, mRetryMs * 2);
        }
    }

    private static void setMode(TouchPanel panel, int mode, boolean enabled) throws RemoteException {
        int status = panel.command(mode, enabled ? 1 : 0);
        if (status != 0) throw new RemoteException("TouchFeature mode " + mode + ": " + status);
    }
}
