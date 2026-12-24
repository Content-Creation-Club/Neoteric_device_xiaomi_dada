// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0
package me.sandai.charging;

import static me.sandai.charging.control.MiChargeClient.CONTROLS;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.util.Log;
import android.widget.Toast;

import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import java.io.IOException;
import java.util.EnumSet;

import me.sandai.charging.control.ChargingControls.Vote;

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

    interface Change { void set(boolean value) throws IOException; }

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
            bypass = toggle(R.string.bypass, value -> CONTROLS.setVote(Vote.BYPASS, value));
            reverse = toggle(R.string.reverse, value -> WirelessSharing.setEnabled(app, value));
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
                    } catch (IOException | RuntimeException e) {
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
            EnumSet<Vote> requested = null;
            try {
                requested = CONTROLS.requestedVotes();
            } catch (IOException | RuntimeException e) {
                Log.w(ChargingApplication.TAG, "Cannot read charge votes", e);
            }
            Boolean sharing = null;
            boolean enough = false;
            int text = R.string.reverse_unavailable;
            try {
                sharing = WirelessSharing.isEnabled();
                if (sharing) {
                    text = R.string.unknown_transfer;
                    text = WirelessSharing.transferSummary();
                } else {
                    Boolean available = WirelessSharing.canShare(app);
                    if (available != null) {
                        enough = available;
                        text = enough ? R.string.reverse_summary : R.string.reserve;
                    }
                }
            } catch (IOException | RuntimeException e) {
                Log.w(ChargingApplication.TAG, "Cannot read wireless sharing", e);
            }
            final EnumSet<Vote> votes = requested;
            final int summary = text;
            final Boolean on = sharing;
            final boolean canEnable = enough;
            return () -> {
                vote(limit, R.string.limit_summary, Vote.LIMIT_80, votes);
                vote(bypass, R.string.bypass_summary, Vote.BYPASS, votes);
                reverse.setSummary(summary);
                reverse.setChecked(Boolean.TRUE.equals(on));
                reverse.setEnabled(on != null && (on || canEnable));
            };
        }

        private void vote(SwitchPreferenceCompat p, int summary, Vote mode, EnumSet<Vote> votes) {
            p.setEnabled(votes != null);
            p.setChecked(votes != null && votes.contains(mode));
            p.setSummary(votes != null ? summary : R.string.votes_unavailable);
        }
    }
}
