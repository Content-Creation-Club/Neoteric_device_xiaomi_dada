// SPDX-License-Identifier: Apache-2.0
package me.sandai.dolby;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.UserHandle;
import android.util.Log;
import android.widget.Toast;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.MainSwitchPreference;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public final class VisionActivity extends CollapsingToolbarBaseActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            finish();
            return;
        }
        setTitle(getTitle());
        if (state == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame, new Page())
                    .commit();
        }
    }

    public static final class Page extends SettingsBasePreferenceFragment {
        private static final Executor WORKER = Executors.newSingleThreadExecutor();
        private MainSwitchPreference toggle;
        private int generation;

        @Override public void onCreatePreferences(Bundle state, String key) {
            setPreferenceScreen(getPreferenceManager().createPreferenceScreen(requireContext()));
            toggle = new MainSwitchPreference(requireContext());
            toggle.setPersistent(false);
            toggle.setTitle(R.string.vision);
            toggle.setOnPreferenceChangeListener((pref, value) -> {
                refresh((Boolean) value);
                return false;
            });
            getPreferenceScreen().addPreference(toggle);
        }

        @Override public void onResume() {
            super.onResume();
            refresh(null);
        }

        @Override public void onPause() {
            generation++;
            super.onPause();
        }

        private void refresh(Boolean change) {
            int token = ++generation;
            toggle.setEnabled(false);
            Context context = requireContext().getApplicationContext();
            WORKER.execute(() -> {
                Vision vision = new Vision(context.getSystemService(DisplayManager.class));
                boolean supported = false, allowed = false, editable = false;
                boolean failed = false;
                try {
                    if (vision.supported()) {
                        if (change != null) {
                            try {
                                vision.setAllowed(change, context.getSharedPreferences(
                                        "vision", Context.MODE_PRIVATE));
                            } catch (RuntimeException e) {
                                failed = true;
                                Log.w("XiaomiDolby", "Vision change rejected", e);
                            }
                        }
                        allowed = vision.allowed();
                        editable = vision.canChange();
                        supported = true;
                    }
                } catch (RuntimeException e) {
                    Log.w("XiaomiDolby", "Vision unavailable", e);
                }
                boolean on = supported && allowed;
                boolean enabled = supported && editable;
                boolean notify = failed;
                int summary = !supported ? R.string.vision_unavailable
                        : editable ? R.string.vision_detail : R.string.hdr_manual;
                context.getMainExecutor().execute(() -> {
                    if (token != generation || !isResumed()) return;
                    toggle.setSummary(summary);
                    toggle.setChecked(on);
                    toggle.setEnabled(enabled);
                    if (notify) Toast.makeText(context, R.string.rejected, Toast.LENGTH_SHORT).show();
                });
            });
        }
    }
}
