// SPDX-License-Identifier: Apache-2.0
package me.sandai.dolby;

import android.widget.Toast;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

abstract class AudioPage extends SettingsBasePreferenceFragment {
    DolbyController controller;
    private int generation;

    abstract Runnable read();

    @Override public void onResume() {
        super.onResume();
        controller = DolbyController.getInstance(requireContext());
        getPreferenceScreen().setEnabled(false);
        controller.observe(() -> load(null));
    }

    @Override public void onPause() {
        generation++;
        controller.observe(null);
        super.onPause();
    }

    void load(Runnable change) {
        int token = ++generation;
        if (change != null) getPreferenceScreen().setEnabled(false);
        controller.submit(change, () -> {
            Runnable render = read();
            return () -> {
                if (token != generation || !isResumed()) return;
                getPreferenceScreen().setEnabled(true);
                render.run();
            };
        }, () -> {
            if (token != generation || !isResumed()) return;
            getPreferenceScreen().setEnabled(false);
            getPreferenceScreen().getPreference(0).setSummary(R.string.dolby_unavailable);
        }, () -> {
            if (isResumed()) Toast.makeText(requireContext(), R.string.rejected,
                    Toast.LENGTH_SHORT).show();
        });
    }
}
