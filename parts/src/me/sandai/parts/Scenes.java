// SPDX-License-Identifier: Apache-2.0
package me.sandai.parts;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.KeyguardManager;
import android.app.TaskStackListener;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Log;
import android.view.Display;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import me.sandai.gestures.TouchModes;

/** One writer, off the main thread. Only select existing CN thermal scenes. */
final class Scenes {
    static final String ENABLED = "scenes";
    static final String TOUCH = "game_touch";
    static final String PREFIX = "app:";
    static final int AUTO = -1, NORMAL = 0, DAILY = 7, MAPS = 10, VIDEO = 11, CAMERA = 15, GAME = 19;
    static final int[] IDS = {AUTO, NORMAL, DAILY, MAPS, VIDEO, CAMERA, GAME};
    private static final File NODE = new File("/sys/class/thermal/thermal_message/sconfig");

    private final PartsApplication app;
    private final Runnable update = this::refresh;
    private Integer previous;
    private Integer applied;
    private boolean ownsGameTouch;
    private boolean listening;
    private boolean retry;

    Scenes(PartsApplication app) { this.app = app; }

    private final TaskStackListener tasks = new TaskStackListener() {
        @Override public void onTaskStackChanged() { schedule(); }
        @Override public void onTaskMovedToFront(ActivityManager.RunningTaskInfo task) { schedule(); }
        @Override public void onTaskFocusChanged(int taskId, boolean focused) { schedule(); }
    };

    private void schedule() {
        app.worker.removeCallbacks(update);
        app.worker.postDelayed(update, 100);
    }

    void start() {
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_USER_SWITCHED);
        filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        app.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) { refresh(); }
        }, filter, null, app.worker);
        refresh();
    }

    static int automatic(ApplicationInfo info) {
        switch (info.category) {
            case ApplicationInfo.CATEGORY_GAME: return GAME;
            case ApplicationInfo.CATEGORY_MAPS: return MAPS;
            case ApplicationInfo.CATEGORY_VIDEO: return VIDEO;
            default: return (info.flags & ApplicationInfo.FLAG_IS_GAME) != 0 ? GAME : AUTO;
        }
    }

    private int target() throws PackageManager.NameNotFoundException {
        PowerManager pm = app.getSystemService(PowerManager.class);
        if (!listening || !pm.isInteractive() || pm.isPowerSaveMode()
                || app.getSystemService(KeyguardManager.class).isKeyguardLocked()
                || ActivityManager.getCurrentUser() != UserHandle.USER_SYSTEM) return AUTO;
        List<ActivityManager.RunningTaskInfo> list = ActivityTaskManager.getInstance()
                .getTasks(1, false, false, Display.DEFAULT_DISPLAY);
        if (list.isEmpty()) return AUTO;
        ActivityManager.RunningTaskInfo task = list.get(0);
        if (task.userId != UserHandle.USER_SYSTEM || task.topActivity == null || !task.isVisible
                || task.getActivityType() != android.app.WindowConfiguration.ACTIVITY_TYPE_STANDARD) {
            return AUTO;
        }
        String pkg = task.topActivity.getPackageName();
        int override = app.prefs.getInt(PREFIX + pkg, AUTO);
        for (int id : IDS) if (id != AUTO && id == override) return id;
        return automatic(app.getPackageManager().getApplicationInfo(pkg, 0));
    }

    static int current() throws IOException {
        return Integer.parseInt(Files.readString(NODE.toPath()).trim());
    }

    private void apply(int next) throws IOException {
        if (next == AUTO && previous == null) return;
        int current = current();
        // An external owner changed the scene. Never undo its selection on exit.
        if (applied != null && current != applied) previous = applied = null;
        if (next == AUTO && previous == null) return;
        int desired = next == AUTO ? previous : next;
        if (current != desired) {
            if (previous == null) previous = current;
            Files.writeString(NODE.toPath(), Integer.toString(desired),
                    java.nio.file.StandardOpenOption.WRITE);
            applied = desired;
            if (current() != desired) throw new IOException("Scene rejected: " + desired);
        }
        if (next == AUTO) previous = applied = null;
    }

    private void gameTouch(boolean enable) throws RemoteException {
        if (!enable && !ownsGameTouch) return;
        IBinder panel = TouchModes.connect();
        int mode = TouchModes.read(panel, TouchModes.GAME);
        if (mode != 0 && mode != 1) throw new RemoteException("Unexpected game mode " + mode);
        if (mode != (enable ? 1 : 0)) {
            TouchModes.set(panel, TouchModes.GAME, enable);
            ownsGameTouch = enable;
        } else if (!enable) {
            ownsGameTouch = false;
        }
    }

    void refresh() {
        app.worker.removeCallbacks(update);
        int next = AUTO;
        boolean failed = false;
        try {
            boolean enabled = app.prefs.getBoolean(ENABLED, false);
            if (enabled != listening) {
                ActivityTaskManager atm = ActivityTaskManager.getInstance();
                if (enabled) atm.registerTaskStackListener(tasks);
                else atm.unregisterTaskStackListener(tasks);
                listening = enabled;
            }
            next = target();
        } catch (RuntimeException | PackageManager.NameNotFoundException e) {
            Log.w(PartsApplication.TAG, "Cannot resolve foreground scene", e);
            failed = true;
        }
        try {
            apply(next);
        } catch (IOException | RuntimeException e) {
            Log.w(PartsApplication.TAG, "Cannot select thermal scene", e);
            failed = true;
        }
        try {
            gameTouch(next == GAME && app.prefs.getBoolean(TOUCH, false));
        } catch (RemoteException | RuntimeException e) {
            Log.w(PartsApplication.TAG, "Cannot change game touch mode", e);
            failed = true;
        }
        retry = failed && !retry;
        if (retry) app.worker.postDelayed(update, 1000);
    }
}
