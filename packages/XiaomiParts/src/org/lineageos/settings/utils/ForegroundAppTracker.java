/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.utils;

import android.app.ActivityTaskManager;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.TaskStackListener;
import android.app.WindowConfiguration;
import android.content.Context;
import android.os.Handler;
import android.os.PowerManager;
import android.os.UserHandle;
import android.util.Log;
import android.view.Display;

import java.util.List;
import java.util.function.Consumer;

/** Resolve all profiles against the same visible task, on a single worker. */
public final class ForegroundAppTracker {
    private final Context context;
    private final Handler handler;
    private final Consumer<String> listener;
    private final Runnable refresh = this::update;
    private final TaskStackListener tasks = new TaskStackListener() {
        @Override public void onTaskStackChanged() { schedule(); }
        @Override public void onTaskMovedToFront(ActivityManager.RunningTaskInfo task) { schedule(); }
        @Override public void onTaskFocusChanged(int taskId, boolean focused) { schedule(); }
    };

    public ForegroundAppTracker(Context context, Handler handler, Consumer<String> listener) {
        this.context = context;
        this.handler = handler;
        this.listener = listener;
    }

    public void start() {
        ActivityTaskManager.getInstance().registerTaskStackListener(tasks);
    }

    public void stop() {
        ActivityTaskManager.getInstance().unregisterTaskStackListener(tasks);
        handler.removeCallbacks(refresh);
        handler.post(() -> listener.accept(null));
    }

    public void schedule() {
        if (!handler.hasCallbacks(refresh)) handler.postDelayed(refresh, 100);
    }

    private void update() {
        String pkg = null;
        try {
            pkg = queryForegroundApp();
        } catch (RuntimeException e) {
            Log.w("ForegroundAppTracker", "Cannot resolve task", e);
        }
        listener.accept(pkg);
    }

    private String queryForegroundApp() {
        PowerManager pm = context.getSystemService(PowerManager.class);
        if (!pm.isInteractive() || pm.isPowerSaveMode()
                || context.getSystemService(KeyguardManager.class).isKeyguardLocked()
                || ActivityManager.getCurrentUser() != UserHandle.USER_SYSTEM) return null;

        List<ActivityManager.RunningTaskInfo> tasks = ActivityTaskManager.getInstance()
                .getTasks(1, false, false, Display.DEFAULT_DISPLAY);
        if (tasks.isEmpty()) return null;
        ActivityManager.RunningTaskInfo task = tasks.get(0);
        if (task.userId != UserHandle.USER_SYSTEM || !task.isVisible || task.topActivity == null
                || task.getActivityType() != WindowConfiguration.ACTIVITY_TYPE_STANDARD) return null;
        return task.topActivity.getPackageName();
    }
}
