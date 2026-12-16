/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Toast;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.SeekBarPreference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.utils.ThreadUtils;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import org.lineageos.settings.R;

public class TouchSettingsFragment extends SettingsBasePreferenceFragment {

    private TouchFeature mTouchFeature;
    private SharedPreferences mPrefs;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.touch_settings, rootKey);
        mTouchFeature = TouchFeature.getInstance(requireContext());
        mPrefs = getPreferenceManager().getSharedPreferences();
        findPreference("touch_game_category").setVisible(false);
        findPreference("touch_general_category").setVisible(false);
        Preference status = new Preference(requireContext());
        status.setSelectable(false);
        status.setTitle(R.string.touch_loading);
        getPreferenceScreen().addPreference(status);

        // Each range requires four synchronous calls to the stock touch HAL.
        ThreadUtils.postOnBackgroundThread(() -> {
            boolean game = TouchUtils.supportsSwitch(mTouchFeature, TouchUtils.MODE_GAME);
            TouchUtils.Tunable[] tunables = new TouchUtils().gameTunables;
            TouchFeature.ModeRange[] ranges = new TouchFeature.ModeRange[tunables.length];
            if (game) {
                for (int i = 0; i < tunables.length; i++) {
                    ranges[i] = mTouchFeature.getModeRange(tunables[i].mode);
                }
            }
            TouchFeature.ModeRange edge = mTouchFeature.getModeRange(TouchUtils.EDGE_MODE);
            TouchFeature.ModeRange glove = mTouchFeature.getModeRange(TouchUtils.MODE_GLOVE);
            boolean hasGlove = glove != null && glove.min == 0 && glove.max == 1;
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded()) return;
                if (!game && !hasGlove && edge == null) {
                    status.setTitle(R.string.unavailable);
                    return;
                }
                getPreferenceScreen().removePreference(status);
                findPreference("touch_game_category").setVisible(game);
                if (game) setupGameControls(tunables, ranges);
                findPreference("touch_general_category").setVisible(edge != null || hasGlove);
                findPreference(TouchUtils.EDGE_KEY).setVisible(edge != null);
                if (edge != null) setupEdgeSuppression(edge);
                SwitchPreferenceCompat toggle = findPreference(TouchUtils.KEY_GLOVE_MODE);
                toggle.setVisible(hasGlove);
                if (hasGlove) {
                    toggle.setChecked(glove.current == 1);
                    toggle.setOnPreferenceChangeListener((p, value) -> {
                        applyMode(p, TouchUtils.MODE_GLOVE, (Boolean) value ? 1 : 0,
                                () -> toggle.setChecked((Boolean) value));
                        return false;
                    });
                }
            });
        });
    }

    private void setupGameControls(TouchUtils.Tunable[] tunables, TouchFeature.ModeRange[] ranges) {
        for (int i = 0; i < tunables.length; i++) {
            TouchUtils.Tunable tunable = tunables[i];
            TouchFeature.ModeRange range = ranges[i];
            SeekBarPreference preference = findPreference(tunable.key);
            preference.setVisible(range != null);
            if (range == null) continue;
            preference.setMax(range.max);
            preference.setMin(range.min);
            preference.setValue(mPrefs.getInt(tunable.key, range.current));
            preference.setOnPreferenceChangeListener((p, value) -> {
                mPrefs.edit().putInt(tunable.key, (Integer) value).apply();
                return true;
            });
        }
    }

    private void setupEdgeSuppression(TouchFeature.ModeRange range) {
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
        preference.setOnPreferenceChangeListener((p, value) -> {
            applyMode(p, TouchUtils.EDGE_MODE, Integer.parseInt((String) value),
                    () -> preference.setValue((String) value));
            return false;
        });
    }

    private void applyMode(Preference control, int mode, int value, Runnable render) {
        control.setEnabled(false);
        String key = control.getKey();
        ThreadUtils.postOnBackgroundThread(() -> {
            boolean applied = mTouchFeature.setModeValue(mode, value);
            if (applied) {
                if (mode == TouchUtils.MODE_GLOVE) {
                    mPrefs.edit().putBoolean(key, value == 1).apply();
                } else {
                    mPrefs.edit().putString(key, String.valueOf(value)).apply();
                }
            }
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded()) return;
                control.setEnabled(true);
                if (applied) render.run();
                else Toast.makeText(requireContext(), R.string.touch_rejected, Toast.LENGTH_SHORT).show();
            });
        });
    }
}
