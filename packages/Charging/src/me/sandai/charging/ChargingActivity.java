// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0
package me.sandai.charging;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Log;
import android.widget.Toast;

import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;

public final class ChargingActivity extends CollapsingToolbarBaseActivity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            finish();
            return;
        }
        setTitle(getTitle());
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame, new Page())
                    .commit();
        }
    }

    interface Change { void set(boolean value) throws RemoteException; }

    public static final class Page extends SettingsBasePreferenceFragment {
        private final Handler ui = new Handler(Looper.getMainLooper());
        private final Runnable poll = () -> load(null, false);
        private ChargingApplication app;
        private SwitchPreferenceCompat limit, bypass, reverse;
        private int generation;

        @Override public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            app = (ChargingApplication) requireActivity().getApplication();
            setPreferenceScreen(getPreferenceManager().createPreferenceScreen(requireContext()));
            limit = toggle(R.string.limit, app::setLimit);
            bypass = toggle(R.string.bypass, value ->
                    MiChargeClient.setVote(MiChargeClient.BYPASS, value));
            reverse = toggle(R.string.reverse, value -> MiChargeClient.setReverse(app, value));
        }

        private SwitchPreferenceCompat toggle(int title, Change change) {
            SwitchPreferenceCompat p = new SwitchPreferenceCompat(requireContext());
            p.setPersistent(false);
            p.setTitle(title);
            p.setSummary(R.string.loading);
            p.setEnabled(false);
            p.setOnPreferenceChangeListener((pref, next) -> {
                load(change, (Boolean) next);
                return false;
            });
            getPreferenceScreen().addPreference(p);
            return p;
        }

        @Override public void onResume() {
            super.onResume();
            poll.run();
        }

        @Override public void onPause() {
            generation++;
            ui.removeCallbacks(poll);
            super.onPause();
        }

        private void load(Change change, boolean value) {
            ui.removeCallbacks(poll);
            int token = ++generation;
            if (change != null) getPreferenceScreen().setEnabled(false);
            app.worker.post(() -> {
                boolean failed = false;
                if (change != null) {
                    try {
                        change.set(value);
                    } catch (RemoteException | RuntimeException e) {
                        Log.w(ChargingApplication.TAG, "Change rejected", e);
                        failed = true;
                    }
                }
                Runnable render = readCharging();
                final boolean notify = failed;
                ui.post(() -> {
                    if (token != generation || !isResumed()) return;
                    getPreferenceScreen().setEnabled(true);
                    render.run();
                    if (notify) Toast.makeText(app, R.string.rejected, Toast.LENGTH_SHORT).show();
                    ui.postDelayed(poll, 3000);
                });
            });
        }

        private Runnable readCharging() {
            int mask = -1;
            try {
                mask = MiChargeClient.votes();
            } catch (RemoteException | RuntimeException e) {
                Log.w(ChargingApplication.TAG, "Cannot read charge votes", e);
            }
            Boolean sharing = null;
            boolean enough = false;
            int text = R.string.reverse_unavailable;
            try {
                sharing = MiChargeClient.reverse();
                if (sharing) {
                    text = R.string.unknown_transfer;
                    text = MiChargeClient.transferring() ? R.string.transferring : R.string.waiting;
                } else {
                    enough = MiChargeClient.canShare(app);
                    text = enough ? R.string.reverse_summary : R.string.reserve;
                }
            } catch (RemoteException | RuntimeException e) {
                Log.w(ChargingApplication.TAG, "Cannot read wireless sharing", e);
            }
            final int votes = mask, summary = text;
            final Boolean on = sharing;
            final boolean canEnable = enough;
            return () -> {
                vote(limit, R.string.limit_summary, MiChargeClient.LIMIT, votes);
                vote(bypass, R.string.bypass_summary, MiChargeClient.BYPASS, votes);
                reverse.setSummary(summary);
                if (on != null) reverse.setChecked(on);
                reverse.setEnabled(on != null && (on || canEnable));
            };
        }

        private void vote(SwitchPreferenceCompat p, int summary, int mode, int mask) {
            p.setEnabled(mask >= 0);
            if (mask >= 0) p.setChecked((mask & mode) != 0);
            p.setSummary(mask >= 0 ? summary : R.string.votes_unavailable);
        }
    }
}
