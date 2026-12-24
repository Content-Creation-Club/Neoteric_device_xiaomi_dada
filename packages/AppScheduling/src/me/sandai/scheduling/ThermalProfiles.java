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

import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;

import java.io.File;
import java.util.Arrays;

import me.sandai.power.ProfilePolicy;
import me.sandai.power.ThermalRequest;
import me.sandai.scheduling.ui.SchedulingClient;

final class ThermalProfiles implements SchedulingClient.Profiles {
    static final String PREFS = "thermal_apps";
    static final String ENABLED = "enabled";
    static final String SCENARIOS = "use_scenarios";
    static final String PERFORMANCE = "performance";
    static final int AUTO = ProfilePolicy.AUTO;
    static final int GAME = AppPolicy.GAME;
    static final int PERFORMANCE_GAME = AppPolicy.PERFORMANCE_GAME;

    // Only the baseline table is probed. mi_thermald selects its hardware-specific variant.
    static final class Profile {
        final int id;
        final int label;
        final boolean supported;

        Profile(int id, int label, String name) {
            this.id = id;
            this.label = label;
            String file = "/etc/thermal-" + name + ".conf";
            supported = id == AUTO || new File("/odm" + file).exists()
                    || new File("/vendor" + file).exists();
        }
    }

    private static final Profile[] PROFILES = {
        new Profile(AUTO, R.string.thermal_default, null),
        new Profile(0, R.string.thermal_normal, "normal"),
        new Profile(7, R.string.thermal_browser, "class0"),
        new Profile(10, R.string.thermal_navigation, "navigation"),
        new Profile(11, R.string.thermal_streaming, "video"),
        new Profile(15, R.string.thermal_camera, "camera"),
        new Profile(5, R.string.thermal_dialer, "phone"),
        new Profile(GAME, R.string.thermal_gaming, "mgame"),
        new Profile(PERFORMANCE_GAME, R.string.thermal_performance_game, "tgame"),
        new Profile(16, R.string.thermal_recording, "4k"),
        new Profile(14, R.string.thermal_video_call, "videochat"),
        new Profile(1, R.string.thermal_transfer, "huanji"),
        new Profile(9, R.string.thermal_arvr, "arvr"),
        new Profile(6, R.string.thermal_evaluation, "nolimits"),
        // Automatic-only outputs. Recording modes 16 and 17 share a curve, not an ID.
        new Profile(17, 0, "4k"),
        new Profile(50, 0, "per-normal"),
        new Profile(57, 0, "per-class0"),
        new Profile(61, 0, "per-video"),
        new Profile(700, 0, "cgame"),
        new Profile(701, 0, "cclassvideo"),
    };

    static final ThermalProfiles CATEGORIES = new ThermalProfiles(false);
    static final ThermalProfiles SCENARIOS_CATALOG = new ThermalProfiles(true);

    final boolean scenarios;

    private ThermalProfiles(boolean scenarios) {
        this.scenarios = scenarios;
    }

    @Override public int sectionOf(String group) {
        return switch (group) {
            case "game" -> GAMING;
            case "other" -> OTHERS;
            default -> GENERAL;
        };
    }

    private static int section(int id) {
        return switch (id) {
            case AUTO, 0, 7, 11 -> GENERAL;
            case GAME, PERFORMANCE_GAME -> GAMING;
            default -> OTHERS;
        };
    }

    private int[] choices(int group) {
        return Arrays.stream(PROFILES)
                .filter(p -> section(p.id) == group && nameRes(p.id) != 0)
                .mapToInt(p -> p.id).toArray();
    }

    @Override public int[] general() { return choices(GENERAL); }
    @Override public int[] gaming() { return choices(GAMING); }
    @Override public int[] others() { return choices(OTHERS); }

    @Override public int nameRes(int id) {
        for (Profile p : PROFILES) {
            if (p.id == id && (scenarios ? p.supported : legacy(id))) return p.label;
        }
        return 0;
    }

    @Override public int summaryRes(int id) {
        return id == AUTO ? R.string.automatic_summary : 0;
    }

    @Override public int canon(int id) {
        return switch (id) {
            case 50 -> 0;
            case 57 -> 7;
            case 61 -> 11;
            default -> id;
        };
    }

    private static boolean legacy(int id) {
        switch (id) {
            case AUTO: case 0: case 5: case 7: case 10: case 11: case 15: case GAME:
                return true;
            default: return false;
        }
    }

    // Reuse the per-package decimal strings in thermal_apps, including an explicit "0".
    static int override(SharedPreferences prefs, String pkg, boolean scenarios) {
        if (pkg == null) return AUTO;
        String value = prefs.getString(pkg, null);
        if (value == null) return AUTO;
        for (Profile p : PROFILES) {
            if (p.label != 0 && (scenarios || legacy(p.id))
                    && Integer.toString(p.id).equals(value)) return p.id;
        }
        return AUTO;
    }

    static int legacyProfile(int override, int category, boolean gameFlag) {
        if (override != AUTO) return override;
        switch (category) {
            case ApplicationInfo.CATEGORY_GAME: return GAME;
            case ApplicationInfo.CATEGORY_MAPS: return 10;
            case ApplicationInfo.CATEGORY_VIDEO: return 11;
            default: return gameFlag ? GAME : AUTO;
        }
    }

    static boolean supports(int profile) {
        for (Profile p : PROFILES) {
            if (p.id == profile) return p.supported;
        }
        return false;
    }

    static ThermalRequest supportedRequest(ThermalRequest request) {
        if (request == null || supports(request.profile)) return request;
        // Do not silently change a saved manual choice when its table disappears.
        if (request.scenario < 0) return null;
        int fallback;
        switch (request.profile) {
            case 18: case 700: fallback = GAME; break;
            case 16: case 17: fallback = 15; break;
            case 57: fallback = 7; break;
            case 61: fallback = 11; break;
            default: return null;
        }
        return supports(fallback) ? new ThermalRequest(request.scenario, fallback) : null;
    }
}
