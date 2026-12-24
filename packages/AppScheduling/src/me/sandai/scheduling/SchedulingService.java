/*
 * Copyright (C) 2020 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package me.sandai.scheduling;

import android.app.ActivityManager.RunningTaskInfo;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemProperties;
import android.util.Log;

import java.io.FileDescriptor;
import java.io.PrintWriter;

import me.sandai.power.ProfilePolicy;
import me.sandai.power.ThermalRequest;

public class SchedulingService extends Service {
    private static final String TAG = "SchedulingService";
    private static final String DAEMON = "init.svc.mi_thermald";
    private final HandlerThread thread = new HandlerThread("AppProfiles");
    private ForegroundAppTracker tracker;
    private Handler worker;
    private SharedPreferences prefs;
    private ThermalSession session;
    private ScenarioPolicy scenarios;
    private ScenarioEvents events;
    private volatile String lastDecision = "initializing";
    private volatile boolean running;
    private volatile boolean stopped;
    private int retries;
    private final Runnable retry = () -> tracker.schedule();
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsChanged =
            (preferences, key) -> tracker.schedule();
    private final Runnable daemonChanged = () -> {
        if (running != daemonRunning()) tracker.schedule();
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            tracker.schedule();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        thread.start();
        worker = new Handler(thread.getLooper());
        tracker = new ForegroundAppTracker(this, worker, this::update);
        worker.post(() -> {
            if (stopped) return;
            SchedulingApplication app = (SchedulingApplication) getApplication();
            prefs = app.preferences();
            prefs.registerOnSharedPreferenceChangeListener(settingsChanged);
            session = new ThermalSession(this);
            scenarios = app.scenarios();
            running = daemonRunning();
        });
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_USER_SWITCHED);
        filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        registerReceiver(receiver, filter);
        SystemProperties.addChangeCallback(daemonChanged);
        tracker.start();
    }

    private static boolean daemonRunning() {
        return "running".equals(SystemProperties.get(DAEMON));
    }

    private ApplicationInfo application(RunningTaskInfo task) {
        if (task == null) return null;
        if (task.topActivityInfo != null) return task.topActivityInfo.applicationInfo;
        try {
            return getPackageManager().getApplicationInfo(task.topActivity.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private void update(RunningTaskInfo task, String floatingPackage, boolean interactive) {
        if (stopped) return;
        worker.removeCallbacks(retry);
        String pkg = task == null ? null : task.topActivity.getPackageName();
        String activity = task == null ? null : task.topActivity.getClassName();
        ApplicationInfo app = application(task);
        int category = app == null ? ApplicationInfo.CATEGORY_UNDEFINED : app.category;
        boolean gameFlag = app != null && (app.flags & ApplicationInfo.FLAG_IS_GAME) != 0;
        boolean enabled = prefs.getBoolean(ThermalProfiles.ENABLED, false);
        boolean takeover = scenarios != null && prefs.getBoolean(ThermalProfiles.SCENARIOS, false);
        boolean performance = ThermalProfiles.supports(50) && prefs.getBoolean(ThermalProfiles.PERFORMANCE, false);
        int override = ThermalProfiles.override(prefs, pkg, takeover);
        int legacy = ThermalProfiles.legacyProfile(override, category, gameFlag);

        if (enabled && scenarios != null && events == null) {
            events = new ScenarioEvents(this, worker, tracker::schedule);
            events.start();
        } else if (!enabled && events != null) {
            events.stop();
            events = null;
        }

        // Observe automatic matching even under manual override, but never apply both decisions.
        boolean inCall = events != null && events.inCall();
        int camera = events == null ? 0 : events.camera(pkg);
        boolean androidGame = category == ApplicationInfo.CATEGORY_GAME || gameFlag;
        ThermalRequest matched = events == null ? null : scenarios.resolve(pkg, activity,
                category, androidGame, inCall, camera, performance, floatingPackage, interactive);
        ProfilePolicy policy = ProfilePolicy.choose(enabled && pkg != null, pkg != null,
                true, override);
        ThermalRequest candidate = ThermalProfiles.supportedRequest(
                AppPolicy.resolve(policy, matched));
        running = daemonRunning();
        ThermalRequest target = takeover
                ? (running ? candidate : null)
                : policy.resolve(null, () -> legacy == ThermalProfiles.AUTO
                        ? null : new ThermalRequest(-1, legacy));
        session.apply(target);

        // Keep the touch switch independent of thermal enablement and the current call profile.
        boolean gameTouch = AppPolicy.gameTouch(override,
                takeover ? scenarios.isGame(pkg, androidGame) : legacy == ThermalProfiles.GAME);
        ForegroundProvider.publish(this, pkg, gameTouch);

        lastDecision = "writer=" + (takeover ? "scenarios" : "legacy")
                + " source=" + policy.source + " pkg=" + pkg + " screen=" + interactive
                + " call=" + inCall + " camera=" + camera + " gameTouchEligible=" + gameTouch
                + " raw=" + (matched == null ? "inactive" : matched.scenario)
                + " mapped=" + profile(matched) + " candidate=" + profile(candidate)
                + " selected=" + profile(target) + " daemonRunning=" + running
                + " daemonAdoption=unknown " + session.status();

        // Retry the current foreground state, never a stale package or target.
        boolean pending = session.needsRetry()
                || (takeover && candidate != null && !running);
        if (!pending) retries = 0;
        else if (retries < 3) worker.postDelayed(retry, 1000L << retries++);
    }

    private static String profile(ThermalRequest request) {
        return request == null ? "none" : Integer.toString(request.profile);
    }

    @Override protected void dump(FileDescriptor fd, PrintWriter writer, String[] args) {
        writer.println(lastDecision);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        tracker.schedule();
        return START_STICKY;
    }

    @Override public void onDestroy() {
        stopped = true;
        unregisterReceiver(receiver);
        SystemProperties.removeChangeCallback(daemonChanged);
        tracker.stop();
        worker.post(() -> {
            if (events != null) events.stop();
            if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(settingsChanged);
            if (session != null) session.apply(null);
            ForegroundProvider.publish(this, null, false);
        });
        thread.quitSafely();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
