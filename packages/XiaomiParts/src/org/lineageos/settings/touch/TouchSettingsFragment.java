/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch;

import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.preference.ListPreference;
import androidx.preference.SeekBarPreference;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import org.lineageos.settings.R;

public class TouchSettingsFragment extends SettingsBasePreferenceFragment {

    private TouchFeature mTouchFeature;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.touch_settings, rootKey);
        mTouchFeature = TouchFeature.getInstance(requireContext());
        final SharedPreferences prefs = getPreferenceManager().getSharedPreferences();
        boolean game = TouchUtils.supportsSwitch(mTouchFeature, TouchUtils.MODE_GAME);
        findPreference("touch_game_category").setVisible(game);
        if (game) {
            for (TouchUtils.Tunable tunable : new TouchUtils().gameTunables) {
                TouchFeature.ModeRange range = mTouchFeature.getModeRange(tunable.mode);
                SeekBarPreference preference = findPreference(tunable.key);
                preference.setVisible(range != null);
                if (range == null) continue;
                preference.setMax(range.max);
                preference.setMin(range.min);
                preference.setValue(prefs.getInt(tunable.key, range.current));
                preference.setOnPreferenceChangeListener((p, value) -> {
                    prefs.edit().putInt(tunable.key, (Integer) value).apply();
                    return true;
                });
            }
        }

        TouchFeature.ModeRange edge = mTouchFeature.getModeRange(TouchUtils.EDGE_MODE);
        boolean glove = TouchUtils.supportsSwitch(mTouchFeature, TouchUtils.MODE_GLOVE);
        findPreference("touch_general_category").setVisible(edge != null || glove);
        findPreference(TouchUtils.EDGE_KEY).setVisible(edge != null);
        if (edge != null) setupEdgeSuppression(edge, prefs);
        androidx.preference.SwitchPreferenceCompat toggle = findPreference(TouchUtils.KEY_GLOVE_MODE);
        toggle.setVisible(glove);
        if (glove) {
            TouchFeature.ModeRange range = mTouchFeature.getModeRange(TouchUtils.MODE_GLOVE);
            toggle.setChecked(range != null && range.current == 1);
            toggle.setOnPreferenceChangeListener((p, value) -> {
                if (!mTouchFeature.setModeValue(TouchUtils.MODE_GLOVE, (Boolean) value ? 1 : 0)) {
                    return false;
                }
                prefs.edit().putBoolean(TouchUtils.KEY_GLOVE_MODE, (Boolean) value).apply();
                return true;
            });
        }
        if (!game && !glove && edge == null) {
            androidx.preference.Preference empty = new androidx.preference.Preference(requireContext());
            empty.setTitle(R.string.unavailable);
            empty.setSelectable(false);
            getPreferenceScreen().addPreference(empty);
        }
    }

    private void setupEdgeSuppression(TouchFeature.ModeRange range, SharedPreferences prefs) {
        final int count = range.max - range.min + 1;
        final CharSequence[] entries = new CharSequence[count];
        final CharSequence[] values = new CharSequence[count];
        for (int i = 0; i < count; i++) {
            final int level = range.min + i;
            entries[i] = getString(R.string.touch_edge_suppression_level, level);
            values[i] = String.valueOf(level);
        }
        final ListPreference preference = findPreference(TouchUtils.EDGE_KEY);
        preference.setEntries(entries);
        preference.setEntryValues(values);
        preference.setValue(String.valueOf(range.current));
        preference.setOnPreferenceChangeListener((pref, value) -> {
            if (!mTouchFeature.setModeValue(TouchUtils.EDGE_MODE, Integer.parseInt((String) value))) {
                return false;
            }
            prefs.edit().putString(TouchUtils.EDGE_KEY, (String) value).apply();
            return true;
        });
    }
}
