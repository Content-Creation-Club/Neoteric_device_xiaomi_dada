/*
 * Copyright (C) 2026 YorokobiMaster
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.dolby;

import android.os.Bundle;
import android.os.UserHandle;

import androidx.preference.ListPreference;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

public class EqualizerActivity extends CollapsingToolbarBaseActivity {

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
                            new EqualizerFragment())
                    .commit();
        }
    }

    public static class EqualizerFragment extends AudioPage {
        private int profile;
        private EqualizerPreference equalizer;
        private ListPreference preset;

        @Override public void onCreatePreferences(Bundle state, String key) {
            setPreferencesFromResource(R.xml.equalizer_prefs, key);
            profile = requireActivity().getIntent().getIntExtra("profile", -1);
            preset = findPreference("equalizer_preset");
            preset.setOnPreferenceChangeListener((pref, value) -> {
                int selected = Integer.parseInt((String) value);
                load(() -> controller.setGraphicEqualizerPreset(profile, selected));
                return false;
            });
            equalizer = findPreference("equalizer_view");
            equalizer.setOnGainsChangedListener((gains, finished) -> {
                if (finished) load(() -> controller.setGraphicEqualizerGains(profile, gains));
            });
        }

        @Override Runnable read() {
            if (!controller.canEdit(profile)) throw new IllegalStateException("Inactive profile");
            int selected = controller.getGraphicEqualizerPreset(profile);
            int[] gains = controller.getActiveGraphicEqualizerGains(profile);
            return () -> {
                preset.setValue(String.valueOf(selected));
                preset.setSummary(preset.getEntry());
                equalizer.setGains(gains);
            };
        }
    }
}
