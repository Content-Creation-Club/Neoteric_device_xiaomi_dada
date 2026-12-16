/*
 * Copyright (C) 2026 YorokobiMaster
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.dolby;

import android.content.Intent;
import android.os.Bundle;
import android.os.UserHandle;

import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.MainSwitchPreference;

import java.util.ArrayList;

public class DolbySettingsActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            finish();
            return;
        }
        setTitle(getTitle());
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new DolbySettingsFragment())
                    .commit();
        }
    }

    public static class DolbySettingsFragment extends AudioPage {
        private MainSwitchPreference enabled;
        private ListPreference profile;
        private Preference equalizer;

        @Override public void onCreatePreferences(Bundle state, String key) {
            setPreferencesFromResource(R.xml.dolby_prefs, key);
            enabled = findPreference("ds_on");
            profile = findPreference("profile");
            equalizer = findPreference("equalizer");
            enabled.setOnPreferenceChangeListener((pref, value) -> {
                load(() -> controller.setDsOn((Boolean) value));
                return false;
            });
            profile.setOnPreferenceChangeListener((pref, value) -> {
                int id = Integer.parseInt((String) value);
                load(() -> controller.setActiveProfile(id));
                return false;
            });
            equalizer.setOnPreferenceClickListener(pref -> {
                startActivity(new Intent(requireContext(), EqualizerActivity.class)
                        .putExtra("profile", Integer.parseInt(profile.getValue())));
                return true;
            });
        }

        @Override Runnable read() {
            int count = controller.profileCount();
            boolean on = controller.isDsOn();
            int current = on ? controller.getActiveProfile() : -1;
            return () -> {
                enabled.setChecked(on);
                enabled.setSummary(null);
                String[] modes = getResources().getStringArray(R.array.sound_modes);
                ArrayList<String> names = new ArrayList<>();
                ArrayList<String> values = new ArrayList<>();
                for (int i = 0; i < DolbyController.PROFILES.length; i++) {
                    int id = DolbyController.PROFILES[i];
                    if (id >= count) continue;
                    names.add(modes[i]);
                    values.add(Integer.toString(id));
                }
                profile.setEntries(names.toArray(new String[0]));
                profile.setEntryValues(values.toArray(new String[0]));
                profile.setValue(Integer.toString(current));
                profile.setSummary(profile.getEntry());
                profile.setEnabled(on);
                equalizer.setEnabled(on && profile.getEntry() != null);
            };
        }
    }
}
