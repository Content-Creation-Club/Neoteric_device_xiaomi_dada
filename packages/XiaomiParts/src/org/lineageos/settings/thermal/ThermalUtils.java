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

package org.lineageos.settings.thermal;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.util.Log;

import org.lineageos.settings.R;
import org.lineageos.settings.utils.ComponentUtils;
import org.lineageos.settings.utils.FileUtils;

public final class ThermalUtils {
    static final String PREFS = "thermal_apps";
    static final String ENABLED = "enabled";
    static final int AUTO = -1;
    // PowerKeeper SwitchProcessor: TGAME (18) is the optimized policy, not generic MGAME.
    static final int GAME = 19;
    static final class Profile {
        final int id;
        final int label;
        Profile(int id, int label) { this.id = id; this.label = label; }
    }
    static final Profile[] PROFILES = {
        new Profile(AUTO, R.string.thermal_default),
        new Profile(0, R.string.thermal_normal),
        new Profile(7, R.string.thermal_browser),
        new Profile(10, R.string.thermal_navigation),
        new Profile(11, R.string.thermal_streaming),
        new Profile(15, R.string.thermal_camera),
        new Profile(5, R.string.thermal_dialer),
        new Profile(GAME, R.string.thermal_gaming),
    };

    private static final String NODE = "/sys/class/thermal/thermal_message/sconfig";
    private final Context context;
    private final SharedPreferences prefs;
    private Integer previous;
    private Integer applied;
    private boolean yielded;

    ThermalUtils(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void startService(Context context) {
        ComponentUtils.setComponentEnabled(context, ThermalActivity.class,
                FileUtils.isFileWritable(NODE) && current() != null);
        context.startService(new Intent(context, ThermalService.class));
    }

    int resolve(String pkg) {
        if (pkg == null) return AUTO;
        String value = prefs.getString(pkg, null);
        for (Profile profile : PROFILES) {
            if (profile.id != AUTO && String.valueOf(profile.id).equals(value)) return profile.id;
        }
        try {
            ApplicationInfo info = context.getPackageManager().getApplicationInfo(pkg, 0);
            switch (info.category) {
                case ApplicationInfo.CATEGORY_GAME: return GAME;
                case ApplicationInfo.CATEGORY_MAPS: return 10;
                case ApplicationInfo.CATEGORY_VIDEO: return 11;
                default: return (info.flags & ApplicationInfo.FLAG_IS_GAME) != 0 ? GAME : AUTO;
            }
        } catch (PackageManager.NameNotFoundException e) {
            return AUTO;
        }
    }

    private static Integer current() {
        String value = FileUtils.readOneLine(NODE);
        if (value == null) return null;
        try {
            int id = Integer.parseInt(value.trim());
            return id < 0 ? null : id;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    boolean needsRelease() { return previous != null; }

    void apply(int scene) {
        if (!prefs.getBoolean(ENABLED, false)) scene = AUTO;
        if (scene == AUTO) yielded = false;
        if (yielded || (scene == AUTO && previous == null)) return;

        Integer active = current();
        if (active == null || !FileUtils.isFileWritable(NODE)) return;
        if (applied != null && !applied.equals(active)) {
            // Another writer took over. Wait until the next unmanaged interval.
            applied = previous = null;
            yielded = scene != AUTO;
            return;
        }
        int target = scene == AUTO ? previous : scene;
        if (active != target) {
            if (!FileUtils.writeLine(NODE, String.valueOf(target))) return;
            if (previous == null) previous = active;
            applied = target;
            if (!applied.equals(current())) {
                Log.w("ThermalUtils", "Cannot confirm scene " + target);
                return;
            }
        }
        if (scene == AUTO) applied = previous = null;
    }
}
