// SPDX-License-Identifier: Apache-2.0
package me.sandai.scheduling;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Process;
import android.telephony.TelephonyManager;
import android.util.ArrayMap;
import android.util.Log;

/** Call and camera inputs, serialized with foreground changes on the app-profile worker. */
final class ScenarioEvents {
    private static final String TAG = "ScenarioEvents";
    private static final String STOCK_CAMERA = "com.android.camera";
    private static final String CAMERA_EVENT = "me.sandai.scheduling.action.CAMERA_EVENT";
    private static final String CAMERA_PERMISSION =
            "com.miui.powerkeeper.permission.FORWARD_CAMERA_EVENT";

    private final Context context;
    private final Handler worker;
    private final Runnable onChanged;
    private final ArrayMap<String, String> owners = new ArrayMap<>();
    private final Runnable expirePending = () -> recordState = 0;
    private CameraManager cameras;
    private boolean started;
    private boolean receiverRegistered;
    private boolean offHook;
    private int recordState;

    ScenarioEvents(Context context, Handler worker, Runnable onChanged) {
        this.context = context;
        this.worker = worker;
        this.onChanged = onChanged;
    }

    boolean inCall() {
        return offHook;
    }

    int camera(String pkg) {
        if (pkg == null || !owners.containsValue(pkg)) return 0;
        return STOCK_CAMERA.equals(pkg) && recordState != 0 ? recordState : 98;
    }

    private void subscribe(String action, String permission) {
        context.registerReceiver(receiver, new IntentFilter(action), permission, worker,
                Context.RECEIVER_EXPORTED);
        receiverRegistered = true;
    }

    void start() {
        if (started) return;
        started = true;
        try {
            subscribe(TelephonyManager.ACTION_PHONE_STATE_CHANGED, null);
            // Same aggregate state as PHONE_STATE, including a call already active at startup.
            TelephonyManager phone = context.getSystemService(TelephonyManager.class);
            offHook = phone != null && phone.getCallState() == TelephonyManager.CALL_STATE_OFFHOOK;
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot initialize call state", e);
        }
        try {
            if (context.checkSelfPermission(android.Manifest.permission.CAMERA_OPEN_CLOSE_LISTENER)
                    != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "Camera ownership callbacks unavailable");
                return;
            }
            CameraManager manager = context.getSystemService(CameraManager.class);
            if (manager == null) return;
            manager.registerAvailabilityCallback(availability, worker);
            cameras = manager;
            subscribe(CAMERA_EVENT, CAMERA_PERMISSION);
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot subscribe to camera events", e);
        }
    }

    void stop() {
        if (!started) return;
        started = false;
        if (receiverRegistered) {
            try {
                context.unregisterReceiver(receiver);
            } catch (RuntimeException e) {
                Log.w(TAG, "Cannot unregister scenario receiver", e);
            }
            receiverRegistered = false;
        }
        if (cameras != null) {
            try {
                cameras.unregisterAvailabilityCallback(availability);
            } catch (RuntimeException e) {
                Log.w(TAG, "Cannot unregister camera listener", e);
            }
            cameras = null;
        }
        worker.removeCallbacks(expirePending);
        owners.clear();
        recordState = 0;
        offHook = false;
    }

    private final CameraManager.AvailabilityCallback availability =
            new CameraManager.AvailabilityCallback() {
        @Override public void onCameraOpened(String id, String pkg) {
            if (!started) return;
            String previous = owners.put(id, pkg);
            if (STOCK_CAMERA.equals(pkg)) worker.removeCallbacks(expirePending);
            else clearIfClosed(previous);
            onChanged.run();
        }

        @Override public void onCameraClosed(String id) {
            if (!started) return;
            String previous = owners.remove(id);
            if (previous == null) return;
            clearIfClosed(previous);
            onChanged.run();
        }
    };

    private void clearIfClosed(String previous) {
        if (STOCK_CAMERA.equals(previous) && !owners.containsValue(STOCK_CAMERA)) {
            worker.removeCallbacks(expirePending);
            recordState = 0;
        }
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!started) return;
            if (TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(intent.getAction())) {
                boolean active = TelephonyManager.EXTRA_STATE_OFFHOOK.equals(
                        intent.getStringExtra(TelephonyManager.EXTRA_STATE));
                if (active == offHook) return;
                offHook = active;
            } else if (CAMERA_EVENT.equals(intent.getAction())
                    && "com.miui.powerkeeper".equals(getSentFromPackage())
                    && getSentFromUid() != Process.INVALID_UID
                    && context.getPackageManager().checkSignatures(getSentFromUid(), Process.myUid())
                            == PackageManager.SIGNATURE_MATCH) {
                recordState = recordingElement(intent);
                worker.removeCallbacks(expirePending);
                // Delivery may beat onCameraOpened. Never apply an unconfirmed recording.
                if (recordState != 0 && !owners.containsValue(STOCK_CAMERA)) {
                    worker.postDelayed(expirePending, 1000);
                }
            } else {
                return;
            }
            onChanged.run();
        }
    };

    private static int recordingElement(Intent intent) {
        String action = intent.getStringExtra("action");
        if ("com.android.camera.action.night_video_in".equals(action)) return 3;
        if (!"record_start".equals(action)) return 0;
        int quality = intent.getIntExtra("quality", -1);
        if (quality == 3001) return 2;
        if (quality != 8) return 0;
        if (intent.getIntExtra("fps", -1) != 60) return 1;
        // FKVideoReceiver emits an extra event 6 for this module; CameraListener maps it to 7.
        return intent.getIntExtra("module", -1) == 227 ? 7 : 2;
    }
}
