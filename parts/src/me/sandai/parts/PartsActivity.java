// SPDX-License-Identifier: Apache-2.0
package me.sandai.parts;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.util.Log;
import android.widget.Toast;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

public abstract class PartsActivity extends CollapsingToolbarBaseActivity {
    public static final class Battery extends PartsActivity {}
    public static final class Profiles extends PartsActivity {}
    public static final class Sound extends PartsActivity {}
    public static final class Video extends PartsActivity {}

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

    interface Change { void run() throws Exception; }
    interface Reader { Runnable read() throws Exception; }

    public static final class Page extends SettingsBasePreferenceFragment {
        private final Handler ui = new Handler(Looper.getMainLooper());
        private PartsApplication app;
        private Reader reader;
        private int generation;
        private final Runnable poll = () -> load(null);

        @Override public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            app = (PartsApplication) requireActivity().getApplication();
            if (requireActivity() instanceof Battery) reader = this::readCharging;
            else if (requireActivity() instanceof Profiles) reader = this::readProfiles;
            else if (requireActivity() instanceof Sound) reader = this::readAtmos;
            else reader = this::readVision;
            setPreferenceScreen(getPreferenceManager().createPreferenceScreen(requireContext()));
            note(R.string.loading);
        }

        @Override public void onResume() {
            super.onResume();
            load(null);
        }

        @Override public void onPause() {
            generation++;
            ui.removeCallbacks(poll);
            super.onPause();
        }

        // Only the UI thread touches preferences. A switch changes after hardware readback.
        private void load(Change change) {
            ui.removeCallbacks(poll);
            int token = ++generation;
            if (change != null) getPreferenceScreen().setEnabled(false);
            app.worker.post(() -> {
                boolean failed = false;
                if (change != null) {
                    try {
                        change.run();
                    } catch (Exception e) {
                        Log.w(PartsApplication.TAG, "Setting rejected", e);
                        failed = true;
                    }
                }
                Runnable content;
                try {
                    content = reader.read();
                } catch (Exception e) {
                    Log.w(PartsApplication.TAG, "Control unavailable", e);
                    content = () -> note(R.string.unavailable);
                }
                final boolean notify = failed;
                final Runnable render = content;
                ui.post(() -> {
                    if (token != generation || !isResumed()) return;
                    PreferenceScreen screen = getPreferenceScreen();
                    screen.removeAll();
                    screen.setEnabled(true);
                    render.run();
                    if (notify) Toast.makeText(app, R.string.rejected, Toast.LENGTH_SHORT).show();
                });
            });
        }

        private void note(int text) {
            Preference p = new Preference(requireContext());
            p.setSummary(text);
            p.setSelectable(false);
            getPreferenceScreen().addPreference(p);
        }

        private SwitchPreferenceCompat toggle(int title, int summary, boolean value,
                java.util.function.Consumer<Boolean> onChange) {
            SwitchPreferenceCompat p = new SwitchPreferenceCompat(requireContext());
            p.setPersistent(false);
            p.setTitle(title);
            p.setSummary(summary);
            p.setChecked(value);
            p.setOnPreferenceChangeListener((pref, next) -> {
                onChange.accept((Boolean) next);
                return false;
            });
            getPreferenceScreen().addPreference(p);
            return p;
        }

        private ListPreference choices(String key, CharSequence title, int[] ids, String[] labels,
                int selected, int limit) {
            ListPreference p = new ListPreference(requireContext());
            p.setKey(key);
            p.setPersistent(false);
            p.setTitle(title);
            p.setDialogTitle(title);
            ArrayList<String> names = new ArrayList<>(), values = new ArrayList<>();
            for (int i = 0; i < ids.length; i++) {
                if (ids[i] >= limit) continue;
                values.add(Integer.toString(ids[i]));
                names.add(labels[i]);
            }
            p.setEntries(names.toArray(new String[0]));
            p.setEntryValues(values.toArray(new String[0]));
            p.setValue(Integer.toString(selected));
            p.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            getPreferenceScreen().addPreference(p);
            return p;
        }

        private Runnable readCharging() {
            int mask = -1;
            boolean supported = false, sharing = false, transfer = false;
            try {
                mask = Charging.votes();
            } catch (Exception e) {
                Log.w(PartsApplication.TAG, "Cannot read charge votes", e);
            }
            try {
                sharing = Charging.reverse();
                supported = true;
                transfer = sharing && Charging.transferring();
            } catch (Exception e) {
                Log.w(PartsApplication.TAG, "Cannot read wireless sharing", e);
            }
            final int votes = mask;
            final boolean available = supported, on = sharing, active = transfer;
            final boolean enough = Charging.canShare(app);
            return () -> {
                if (votes < 0) {
                    note(R.string.votes_unavailable);
                } else {
                    vote(R.string.limit, R.string.limit_summary, Charging.LIMIT, votes);
                    vote(R.string.bypass, R.string.bypass_summary, Charging.BYPASS, votes);
                }
                if (available) {
                    int text = on ? (active ? R.string.transferring : R.string.waiting)
                            : (enough ? R.string.reverse_summary : R.string.reserve);
                    toggle(R.string.reverse, text, on, value ->
                            load(() -> Charging.setReverse(app, value)))
                            .setEnabled(enough || on);
                    if (on) ui.postDelayed(poll, 3000);
                } else {
                    note(R.string.reverse_unavailable);
                }
            };
        }

        private void vote(int title, int summary, int mode, int mask) {
            toggle(title, summary, (mask & mode) != 0, value -> load(() -> {
                Charging.setVote(mode, value);
                if (mode == Charging.LIMIT) {
                    app.prefs.edit().putBoolean(Charging.LIMIT_KEY, value).apply();
                }
            }));
        }

        private Runnable readAtmos() {
            Atmos dap = app.atmos;
            boolean on = dap.enabled();
            int count = dap.count();
            int profile = dap.profile();
            return () -> {
                toggle(R.string.atmos, R.string.atmos_summary, on, value -> load(() -> {
                    dap.setEnabled(value);
                    app.prefs.edit().putBoolean(Atmos.ENABLED, value).apply();
                }));
                ListPreference p = choices(Atmos.PROFILE, getString(R.string.sound_profile),
                        Atmos.PROFILES, getResources().getStringArray(R.array.sound_modes), profile, count);
                p.setEnabled(on && p.getEntries().length > 0);
                p.setOnPreferenceChangeListener((pref, value) -> {
                    int id = Integer.parseInt((String) value);
                    load(() -> {
                        dap.setProfile(id);
                        app.prefs.edit().putInt(Atmos.PROFILE, id).putBoolean(Atmos.ENABLED, true).apply();
                    });
                    return false;
                });
            };
        }

        private Runnable readVision() {
            Vision vision = new Vision(app.getSystemService(DisplayManager.class));
            if (!vision.supported()) return () -> note(R.string.vision_unavailable);
            boolean allowed = vision.allowed(), editable = vision.canChange();
            return () -> toggle(R.string.vision, editable ? R.string.vision_detail : R.string.hdr_manual,
                    allowed, value -> load(() -> vision.setAllowed(value, app.prefs))).setEnabled(editable);
        }

        private static final class Entry {
            final String pkg, label;
            final int automatic;

            Entry(ApplicationInfo info, PackageManager pm) {
                pkg = info.packageName;
                label = info.loadLabel(pm).toString();
                automatic = Scenes.automatic(info);
            }
        }

        private Runnable readProfiles() throws Exception {
            Scenes.current();
            boolean enabled = app.prefs.getBoolean(Scenes.ENABLED, false);
            boolean touch = app.prefs.getBoolean(Scenes.TOUCH, false);
            ArrayList<Entry> apps = new ArrayList<>();
            if (enabled) {
                PackageManager pm = app.getPackageManager();
                Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                Set<String> seen = new HashSet<>();
                for (ResolveInfo result : pm.queryIntentActivities(launch, 0)) {
                    ApplicationInfo info = result.activityInfo.applicationInfo;
                    if (seen.add(info.packageName)) apps.add(new Entry(info, pm));
                }
                Collator collator = Collator.getInstance();
                apps.sort((a, b) -> collator.compare(a.label, b.label));
            }
            return () -> {
                toggle(R.string.profiles, R.string.scene_detail, enabled,
                        on -> load(() -> saveSwitch(Scenes.ENABLED, on)));
                if (!enabled) return;
                toggle(R.string.game_touch, R.string.touch_summary, touch,
                        on -> load(() -> saveSwitch(Scenes.TOUCH, on)));
                String[] names = getResources().getStringArray(R.array.scenes);
                for (Entry item : apps) {
                    String key = Scenes.PREFIX + item.pkg;
                    String[] options = names.clone();
                    for (int i = 1; i < Scenes.IDS.length; i++) {
                        if (Scenes.IDS[i] == item.automatic) {
                            options[0] = getString(R.string.auto_profile, names[i]);
                        }
                    }
                    ListPreference p = choices(key, item.label, Scenes.IDS, options,
                            app.prefs.getInt(key, Scenes.AUTO), Integer.MAX_VALUE);
                    p.setOnPreferenceChangeListener((pref, value) -> {
                        int id = Integer.parseInt((String) value);
                        if (id == Scenes.AUTO) app.prefs.edit().remove(key).apply();
                        else app.prefs.edit().putInt(key, id).apply();
                        app.worker.post(app.scenes::refresh);
                        return true;
                    });
                }
            };
        }

        private void saveSwitch(String key, boolean on) {
            app.prefs.edit().putBoolean(key, on).apply();
            app.scenes.refresh();
        }
    }
}
