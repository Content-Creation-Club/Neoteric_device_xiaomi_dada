// SPDX-License-Identifier: Apache-2.0

package me.sandai.scheduling;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.util.Log;

import me.sandai.power.ThermalRequest;

import me.sandai.scheduling.ScenarioRules.Category;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Android inputs for the Xiaomi 15 PowerKeeper rules. Construct on the app-profile worker. */
final class ScenarioPolicy {
    private final ScenarioRules rules;

    ScenarioPolicy(Context context) {
        try (InputStream in = context.getResources().openRawResource(R.raw.thermal_scenarios)) {
            rules = new ScenarioRules(in);
        } catch (IOException | IllegalArgumentException e) {
            throw new IllegalStateException("Invalid bundled thermal profiles", e);
        }
        try (InputStream in = new FileInputStream("/odm/etc/setting.xml")) {
            rules.useOdm(in);
        } catch (IOException | IllegalArgumentException | SecurityException e) {
            Log.w("ScenarioPolicy", "Using bundled thermal rules: " + e.getMessage());
        }
    }

    String group(String pkg, int category, boolean game) {
        return rules.group(pkg, categoryOf(category), game);
    }

    boolean isGame(String pkg, boolean androidGame) {
        return rules.isGame(pkg, androidGame);
    }

    ThermalRequest resolve(String pkg, String activity, int category, boolean game, boolean inCall,
            int camera, boolean performance, String floatingPackage, boolean interactive) {
        return rules.resolve(pkg, activity, categoryOf(category), game, inCall, camera,
                performance, floatingPackage, interactive);
    }

    private static Category categoryOf(int category) {
        switch (category) {
            case ApplicationInfo.CATEGORY_GAME: return Category.GAME;
            case ApplicationInfo.CATEGORY_MAPS: return Category.MAPS;
            case ApplicationInfo.CATEGORY_VIDEO: return Category.VIDEO;
            default: return Category.OTHER;
        }
    }
}
