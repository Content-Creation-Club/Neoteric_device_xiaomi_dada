/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.scheduling;

import android.app.ActivityManager;
import android.app.ActivityManager.RunningTaskInfo;
import android.app.ActivityTaskManager;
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

/** Resolve all profiles against the same visible task, on a single worker. */
public final class ForegroundAppTracker {
    public interface Listener {
        void onForegroundChanged(RunningTaskInfo task, String floatingPackage, boolean interactive);
    }

    private final Context context;
    private final Handler handler;
    private final Listener listener;
    private final Runnable refresh = this::update;
    private final TaskStackListener tasks = new TaskStackListener() {
        @Override public void onTaskStackChanged() { schedule(); }
        @Override public void onTaskMovedToFront(ActivityManager.RunningTaskInfo task) { schedule(); }
        @Override public void onTaskFocusChanged(int taskId, boolean focused) { schedule(); }
    };

    public ForegroundAppTracker(Context context, Handler handler, Listener listener) {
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
    }

    public void schedule() {
        if (!handler.hasCallbacks(refresh)) handler.postDelayed(refresh, 100);
    }

    private void update() {
        RunningTaskInfo top = null;
        String floating = null;
        boolean interactive = false;
        try {
            PowerManager pm = context.getSystemService(PowerManager.class);
            interactive = pm.isInteractive();
            List<RunningTaskInfo> tasks = interactive && !pm.isPowerSaveMode()
                    && !context.getSystemService(KeyguardManager.class).isKeyguardLocked()
                    && ActivityManager.getCurrentUser() == UserHandle.USER_SYSTEM
                    ? ActivityTaskManager.getInstance().getTasks(8, false, false,
                            Display.DEFAULT_DISPLAY) : List.of();
            for (RunningTaskInfo task : tasks) {
                if (!task.isVisible || task.userId != UserHandle.USER_SYSTEM
                        || task.topActivity == null
                        || task.getActivityType() != WindowConfiguration.ACTIVITY_TYPE_STANDARD) {
                    continue;
                }
                // Keep the original top-task scope. Other visible tasks only supply FloatWindow.
                if (task == tasks.get(0)) top = task;
                if (floating == null && WindowConfiguration.isFloating(task.getWindowingMode())) {
                    floating = task.topActivity.getPackageName();
                }
            }
        } catch (RuntimeException e) {
            Log.w("ForegroundAppTracker", "Cannot resolve task", e);
        }
        listener.onForegroundChanged(top, top == null ? null : floating, interactive);
    }
}
