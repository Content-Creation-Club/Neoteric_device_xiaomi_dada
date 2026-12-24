// SPDX-License-Identifier: Apache-2.0
package me.sandai.power;

import android.app.BroadcastOptions;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.os.Process;
import android.os.UserHandle;

/** The stock camera explicitly addresses its recording broadcasts to com.miui.powerkeeper. */
public final class CameraReceiver extends BroadcastReceiver {
    private static final String CAMERA = "com.android.camera";
    private static final String PERMISSION = "com.android.camera.permission.DebugProvider";

    @Override public void onReceive(Context context, Intent intent) {
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM || !trustedCamera(context)) return;

        String action = intent.getAction();
        Intent event = new Intent("me.sandai.scheduling.action.CAMERA_EVENT")
                .setPackage("me.sandai.scheduling")
                .putExtra("action", action);
        if ("record_start".equals(action)) {
            event.putExtra("quality", intent.getIntExtra("quality", -1))
                    .putExtra("fps", intent.getIntExtra("fps", -1))
                    .putExtra("module", intent.getIntExtra("module", -1));
        } else if (!"record_end".equals(action)
                && !"com.android.camera.action.night_video_in".equals(action)
                && !"com.android.camera.action.night_video_out".equals(action)) {
            return;
        }

        context.sendBroadcast(event, android.Manifest.permission.CAMERA_OPEN_CLOSE_LISTENER,
                BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle());
    }

    private boolean trustedCamera(Context context) {
        // A user-installed package must not be able to define the missing camera permission.
        PackageManager pm = context.getPackageManager();
        try {
            ApplicationInfo camera = pm.getApplicationInfo(CAMERA, 0);
            PermissionInfo permission = pm.getPermissionInfo(PERMISSION, 0);
            int sender = getSentFromUid();
            return camera.isSystemApp() && CAMERA.equals(permission.packageName)
                    && permission.getProtection() == PermissionInfo.PROTECTION_SIGNATURE
                    && permission.getProtectionFlags() == 0
                    && (sender == Process.INVALID_UID || sender == camera.uid);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }
}
