// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0
package me.sandai.charging;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.util.Log;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;
import com.android.settingslib.widget.SliderPreference;

import java.io.IOException;
import java.util.EnumSet;

import me.sandai.charging.control.ChargingControls;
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

    interface Change<T> { void set(T value) throws IOException; }

    public static final class Page extends SettingsBasePreferenceFragment {
        private final Handler ui = new Handler(Looper.getMainLooper());
        private final Runnable poll = () -> load(null, null);
        private ChargingApplication app;
        private SliderPreference limit;
        private SwitchPreferenceCompat bypass, quiet, reverse;
        private int generation;

        @Override public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            app = (ChargingApplication) requireActivity().getApplication();
            setPreferenceScreen(getPreferenceManager().createPreferenceScreen(requireContext()));
            limit = new SliderPreference(requireContext());
            limit.setMin(70);
            limit.setSliderIncrement(1);
            limit.setValue(100);
            limit.setShowSliderValue(true);
            limit.setLabelFormater(value -> getString(R.string.percent, (int) value));
            limit.setTextStart(R.string.limit_min);
            limit.setTextEnd(R.string.limit_max);
            limit.setOnPreferenceChangeListener((pref, next) -> {
                load(app::setLimit, (Integer) next);
                return true;
            });
            add(limit, R.string.limit);
            bypass = toggle(R.string.bypass, value -> ChargingControls.setVote(Vote.BYPASS, value));
            quiet = toggle(R.string.quiet, app::setQuiet);
            reverse = toggle(R.string.reverse, value -> WirelessSharing.setEnabled(app, value));
        }

        private void add(Preference p, int title) {
            p.setPersistent(false);
            p.setTitle(title);
            p.setSummary(R.string.loading);
            p.setEnabled(false);
            getPreferenceScreen().addPreference(p);
        }

        private SwitchPreferenceCompat toggle(int title, Change<Boolean> change) {
            SwitchPreferenceCompat p = new SwitchPreferenceCompat(requireContext());
            p.setOnPreferenceChangeListener((pref, next) -> {
                load(change, (Boolean) next);
                return false;
            });
            add(p, title);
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

        private <T> void load(Change<T> change, T value) {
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
                requested = ChargingControls.requestedVotes();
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
            final int percent = votes != null && !votes.contains(Vote.ENDURANCE)
                    ? 100 : app.requestedLimit;
            final int summary = text;
            final Boolean on = sharing;
            final boolean canEnable = enough;
            return () -> {
                limit.setEnabled(votes != null);
                limit.setValue(percent);
                if (votes == null) {
                    limit.setSummary(R.string.votes_unavailable);
                } else if (percent == 100) {
                    limit.setSummary(R.string.limit_off);
                } else {
                    limit.setSummary(getString(R.string.limit_summary, percent, percent - 5));
                }
                vote(bypass, R.string.bypass_summary, Vote.BYPASS, votes);
                vote(quiet, R.string.quiet_summary, Vote.WIRELESS_QUIET, votes);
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
