// SPDX-License-Identifier: Apache-2.0
package me.sandai.scheduling;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Process;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import me.sandai.scheduling.ui.SchedulingClient;

public final class SchedulingApplication extends Application implements SchedulingClient.Factory {
    final ExecutorService requests = Executors.newSingleThreadExecutor();
    private SharedPreferences preferences;
    private ScenarioPolicy policy;
    private boolean loaded;

    @Override public SchedulingClient createClient() {
        return new LocalClient(this);
    }

    // Both workers use the same immutable rule set. Never load credential storage at process start.
    synchronized ScenarioPolicy scenarios() {
        if (!loaded) {
            try {
                policy = new ScenarioPolicy(this);
            } catch (RuntimeException e) {
                Log.w("Scheduling", "Cannot load scenarios; keeping app categories", e);
            }
            loaded = true;
        }
        return policy;
    }

    synchronized SharedPreferences preferences() {
        if (preferences == null) {
            preferences = getSharedPreferences(ThermalProfiles.PREFS, MODE_PRIVATE);
            if (preferences.getAll().isEmpty()) importPreferences();
        }
        return preferences;
    }

    private void importPreferences() {
        SharedPreferences.Editor editor = preferences.edit();
        try {
            Context old = createPackageContext("org.lineageos.settings", 0);
            if (old.getApplicationInfo().uid == Process.myUid()) {
                old.getSharedPreferences(ThermalProfiles.PREFS, MODE_PRIVATE).getAll()
                        .forEach((key, value) -> {
                            if (value instanceof Boolean flag) editor.putBoolean(key, flag);
                            if (value instanceof String id && !"-1".equals(id)) {
                                editor.putString(key, id);
                            }
                        });
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            // Fresh install without the old settings package.
        }
        // Never resurrect a cleared override when the last package returns to automatic.
        if (!editor.putBoolean("imported", true).commit()) {
            Log.w("Scheduling", "Could not persist scheduling preferences");
        }
    }
}
