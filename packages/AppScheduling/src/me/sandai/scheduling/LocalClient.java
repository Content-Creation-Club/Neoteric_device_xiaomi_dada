// SPDX-License-Identifier: Apache-2.0
package me.sandai.scheduling;

import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;

import me.sandai.power.ProfilePolicy;
import me.sandai.power.SchedulingKeys;
import me.sandai.power.ThermalRequest;
import me.sandai.scheduling.ui.SchedulingClient;

import static me.sandai.scheduling.ThermalProfiles.*;

/** The settings page previews an app at rest. Only the service applies live event inputs. */
final class LocalClient implements SchedulingClient, SchedulingKeys {
    private final SchedulingApplication app;
    private StateCallback listener;
    private ThermalProfiles catalog;
    private int generation;
    private boolean closed;

    LocalClient(SchedulingApplication app) {
        this.app = app;
    }

    @Override public Profiles profiles() { return catalog; }

    @Override public void start(StateCallback callback) {
        listener = callback;
        refresh();
    }

    @Override public void stop() {
        generation++;
        listener = null;
    }

    @Override public void shutdown() {
        stop();
        closed = true;
    }

    private void deliver(Runnable callback) {
        app.getMainExecutor().execute(() -> {
            if (!closed) callback.run();
        });
    }

    @Override public void refresh() {
        if (listener == null) return;
        int request = ++generation;
        if (!Process.myUserHandle().isSystem()) {
            listener.onState(null, null);
            return;
        }
        app.requests.execute(() -> {
            SharedPreferences prefs = app.preferences();
            boolean available = app.scenarios() != null;
            boolean scenarios = available && prefs.getBoolean(SCENARIOS, false);
            boolean performance = supports(50) && prefs.getBoolean(PERFORMANCE, false);
            boolean enabled = prefs.getBoolean(ENABLED, false);
            ThermalProfiles profiles = scenarios ? SCENARIOS_CATALOG : CATEGORIES;
            Bundle overrides = new Bundle();
            prefs.getAll().forEach((pkg, value) -> {
                if (!(value instanceof String)) return;
                int id = override(prefs, pkg, scenarios);
                if (id != AUTO) overrides.putInt(pkg, id);
            });
            Bundle state = new Bundle();
            state.putBundle(KEY_OVERRIDES, overrides);
            state.putBoolean(KEY_PERFORMANCE_MODE, scenarios && performance);
            state.putInt("mode", !enabled ? 0 : !scenarios ? 1 : performance ? 3 : 2);
            state.putInt("modeCount", !available ? 2 : supports(50) ? 4 : 3);
            Integer original = ThermalSession.current();
            state.putBoolean("restorable", original != null && original >= 0);
            deliver(() -> {
                if (generation != request) return;
                catalog = profiles;
                listener.onState(profiles, state);
            });
        });
    }

    void setMode(int mode, OpCallback callback) {
        app.requests.execute(() -> {
            SharedPreferences.Editor edit = app.preferences().edit().putBoolean(ENABLED, mode != 0);
            if (mode != 0) edit.putBoolean(SCENARIOS, mode >= 2);
            if (mode >= 2) edit.putBoolean(PERFORMANCE, mode == 3);
            boolean saved = edit.commit();
            deliver(() -> callback.onResult(saved));
        });
    }

    @Override public void getAppPolicy(String pkg, PolicyCallback callback) {
        boolean scenarios = catalog.scenarios;
        app.requests.execute(() -> {
            try {
                Bundle policy = preview(pkg, scenarios);
                deliver(() -> callback.onPolicy(policy));
            } catch (PackageManager.NameNotFoundException e) {
                deliver(callback::onError);
            } catch (RuntimeException e) {
                Log.w("Scheduling", "Cannot read app policy", e);
                deliver(callback::onError);
            }
        });
    }

    private Bundle preview(String pkg, boolean scenarios) throws PackageManager.NameNotFoundException {
        SharedPreferences prefs = app.preferences();
        ApplicationInfo info = app.getPackageManager().getApplicationInfo(pkg, 0);
        boolean game = info.category == ApplicationInfo.CATEGORY_GAME
                || (info.flags & ApplicationInfo.FLAG_IS_GAME) != 0;
        int fixed = override(prefs, pkg, scenarios);
        int automatic = legacyProfile(AUTO, info.category, game);
        String group = game ? "game" : automatic == 10 ? "other" : "general";
        if (scenarios) {
            ScenarioPolicy rules = app.scenarios();
            boolean performance = supports(50) && prefs.getBoolean(PERFORMANCE, false);
            ThermalRequest matched = rules.resolve(pkg, null, info.category, game,
                    false, 0, performance, null, true);
            ThermalRequest request = supportedRequest(AppPolicy.resolve(
                    ProfilePolicy.choose(true, true, true, AUTO), matched));
            automatic = request == null ? AUTO : request.profile;
            group = rules.group(pkg, info.category, game);
        }
        Bundle result = new Bundle();
        result.putInt(KEY_OVERRIDE_PROFILE, fixed);
        result.putInt(KEY_SELECTED_PROFILE, fixed != AUTO ? fixed : automatic);
        result.putString(KEY_STOCK_GROUP, group);
        return result;
    }

    @Override public void setAppProfile(String pkg, int id, OpCallback callback) {
        if (id != AUTO && catalog.nameRes(id) == 0) {
            callback.onResult(false);
            return;
        }
        app.requests.execute(() -> {
            SharedPreferences.Editor edit = app.preferences().edit();
            if (id == AUTO) edit.remove(pkg);
            else edit.putString(pkg, Integer.toString(id));
            boolean saved = edit.commit();
            deliver(() -> callback.onResult(saved));
        });
    }
}
