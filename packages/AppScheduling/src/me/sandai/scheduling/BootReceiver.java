// SPDX-License-Identifier: Apache-2.0
package me.sandai.scheduling;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Process;

public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (Process.myUserHandle().isSystem()) {
            context.startService(new Intent(context, SchedulingService.class));
        }
    }
}
