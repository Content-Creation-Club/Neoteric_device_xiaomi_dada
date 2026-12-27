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

/** Keep the latest gesture requests on the worker and replay them when the HAL registers. */
final class TouchFeature {
    private static final String TAG = "WakeGestures";
    private TouchPanel mPanel;
    private boolean mFingerprint;
    private Boolean mDoubleTap;

    TouchFeature(Handler handler) {
        try {
            TouchClient.watch(handler, panel -> {
                mPanel = panel;
                applyFingerprint();
                if (mDoubleTap != null) setMode(DOUBLE_TAP, mDoubleTap);
            });
        } catch (RemoteException | SecurityException e) {
            Slog.w(TAG, "Cannot watch TouchFeature", e);
        }
    }

    void setFingerprintActive(boolean active) {
        if (mFingerprint == active) return;
        mFingerprint = active;
        if (mPanel != null) applyFingerprint();
    }

    private void applyFingerprint() {
        // The vendor daemon owns physical contact. Enable the panel before authentication
        // and release it even if the authentication command fails.
        if (mFingerprint) {
            if (setMode(FOD_ENABLE, true)) setMode(FOD_AUTH_STATE, true);
        } else {
            setMode(FOD_AUTH_STATE, false);
            setMode(FOD_ENABLE, false);
        }
    }

    boolean setDoubleTap(boolean enabled) {
        mDoubleTap = enabled;
        return mPanel == null || setMode(DOUBLE_TAP, enabled);
    }

    private boolean setMode(int mode, boolean enabled) {
        try {
            int status = mPanel.command(mode, enabled ? 1 : 0);
            if (status == 0) return true;
            Slog.w(TAG, "Touch mode " + mode + " rejected: " + status);
        } catch (RemoteException | RuntimeException e) {
            Slog.w(TAG, "Cannot set touch mode " + mode, e);
        }
        return false;
    }
}
