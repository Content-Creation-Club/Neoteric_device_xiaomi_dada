/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.dcdimming;

import android.os.Bundle;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import org.lineageos.settings.R;

public class DcDimmingSettingsFragment extends SettingsBasePreferenceFragment {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.dc_dimming_settings, rootKey);
        androidx.preference.SwitchPreferenceCompat toggle =
                findPreference(DcDimmingUtils.KEY_DC_DIMMING);
        Boolean current = DcDimmingUtils.readEnabled();
        toggle.setEnabled(current != null);
        toggle.setChecked(Boolean.TRUE.equals(current));
        toggle.setOnPreferenceChangeListener((preference, newValue) -> {
            if (!DcDimmingUtils.setEnabled((Boolean) newValue)) return false;
            getPreferenceManager().getSharedPreferences().edit()
                    .putBoolean(DcDimmingUtils.KEY_DC_DIMMING, (Boolean) newValue).apply();
            return true;
        });
    }
}
