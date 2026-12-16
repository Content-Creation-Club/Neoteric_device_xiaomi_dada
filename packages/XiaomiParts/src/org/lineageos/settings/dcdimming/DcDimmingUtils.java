/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.dcdimming;

import android.content.Context;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.utils.ComponentUtils;
import org.lineageos.settings.utils.FileUtils;

public final class DcDimmingUtils {

    static final String KEY_DC_DIMMING = "dc_dimming";

    private static final String DISP_PARAM_NODE = "/sys/class/mi_display/disp-DSI-0/disp_param";
    // DISP_FEATURE_DC in the mi_disp driver
    private static final int DISP_FEATURE_DC = 8;

    private DcDimmingUtils() {
        // This class is not supposed to be instantiated
    }

    public static void onBootCompleted(Context context) {
        final boolean supported = isSupported();
        ComponentUtils.setComponentEnabled(context, DcDimmingActivity.class, supported);
        if (supported && PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(KEY_DC_DIMMING, false)) {
            setEnabled(true);
        }
    }

    static Boolean readEnabled() {
        try (java.io.BufferedReader reader = new java.io.BufferedReader(
                new java.io.FileReader(DISP_PARAM_NODE))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String value = line.trim();
                if (value.equals("dc_mode[08]: 0")) return false;
                if (value.equals("dc_mode[08]: 1")) return true;
            }
        } catch (java.io.IOException e) {
            android.util.Log.w("DcDimming", "Cannot read display features", e);
        }
        return null;
    }

    static boolean isSupported() {
        return FileUtils.isFileWritable(DISP_PARAM_NODE) && readEnabled() != null;
    }

    static boolean setEnabled(boolean enabled) {
        return isSupported() && FileUtils.writeLine(DISP_PARAM_NODE,
                DISP_FEATURE_DC + " " + (enabled ? 1 : 0))
                && Boolean.valueOf(enabled).equals(readEnabled());
    }
}
