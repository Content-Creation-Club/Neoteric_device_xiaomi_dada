/*
 * Copyright (C) 2026 YorokobiMaster
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.dolby;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;

/**
 * Owns the single process-wide DolbyAudioEffect instance and persists the
 * user's choices. The effect is created on the global output mix, so this
 * process must stay alive for processing to remain active; the app is marked
 * android:persistent to guarantee that.
 */
public class DolbyController {

    private static final String TAG = "XiaomiDolby";

    private static final String PREFS = "dolby";
    private static final String KEY_DS_ON = "ds_on";
    private static final String KEY_PROFILE = "profile";
    private static final String KEY_GRAPHIC_EQUALIZER_GAINS = "geq_gains";
    private static final String KEY_GRAPHIC_EQUALIZER_PRESET = "geq_preset";

    // ODM dax-default.xml: default group. IDs 4–7 are mobility profiles.
    static final int[] PROFILES = {0, 1, 2, 8};

    public static final int GRAPHIC_EQUALIZER_CONTROL_COUNT = 10;
    public static final int GRAPHIC_EQUALIZER_PRESET_COUNT = 9;
    public static final int GRAPHIC_EQUALIZER_MIN_QUARTER_DB = -24;
    public static final int GRAPHIC_EQUALIZER_MAX_QUARTER_DB = 24;

    // Stock MiSound GEQ curves, expressed in quarter-decibel units.
    private static final int[][] GRAPHIC_EQUALIZER_PRESET_GAINS = {
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            {16, 4, -8, -1, 0, -8, 0, -8, 2, 16},
            {0, 0, 0, -4, -4, -12, -2, 0, 0, 0},
            {-8, -2, -20, -4, 0, 0, -2, -12, -2, 0},
            {0, 0, 0, 0, 2, 12, 4, 24, 8, 24},
            {12, 0, -12, -2, -2, -12, -2, 0, 0, 8},
            {8, 8, -24, -8, 12, 4, 0, 4, 0, 8},
            {12, 4, -4, 0, -2, -12, -2, 0, 0, 0},
            {8, 0, 0, -5, -4, -16, 0, 0, 0, 0},
    };

    private static final int MAX_CREATE_ATTEMPTS = 30;
    private static final long CREATE_RETRY_DELAY_MS = 1000;

    private static DolbyController sInstance;

    private final SharedPreferences mPrefs;
    private final Handler mHandler;
    private final Handler mUi = new Handler(Looper.getMainLooper());
    private Runnable mRefresh;
    private final AudioManager mAudio;
    private boolean mRegistered;
    private final Runnable mCreateEffect = this::tryCreateEffect;

    private DolbyAudioEffect mEffect;
    private int mCreateAttempts;

    public static synchronized DolbyController getInstance(Context context) {
        if (sInstance == null) {
            sInstance = new DolbyController(context.getApplicationContext());
        }
        return sInstance;
    }

    private DolbyController(Context context) {
        mPrefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        mHandler = new Handler(thread.getLooper());
        mAudio = context.getSystemService(AudioManager.class);
    }

    void init() {
        mHandler.post(this::connect);
    }

    void observe(Runnable refresh) {
        mRefresh = refresh;
        if (refresh != null) {
            mHandler.post(() -> {
                if (mEffect == null) connect();
                else notifyUi();
            });
        }
    }

    private void notifyUi() {
        mUi.post(() -> {
            if (mRefresh != null) mRefresh.run();
        });
    }

    private void connect() {
        mHandler.removeCallbacks(mCreateEffect);
        mCreateAttempts = 0;
        tryCreateEffect();
    }

    private void tryCreateEffect() {
        releaseEffect();
        try {
            if (!mRegistered) {
                mAudio.setAudioServerStateCallback(mHandler::post,
                        new AudioManager.AudioServerStateCallback() {
                            @Override public void onAudioServerDown() {
                                mHandler.removeCallbacks(mCreateEffect);
                                releaseEffect();
                                notifyUi();
                            }

                            @Override public void onAudioServerUp() {
                                connect();
                            }
                        });
                mRegistered = true;
            }
            mEffect = new DolbyAudioEffect();
            mEffect.setControlStatusListener((effect, control) -> {
                if (effect == mEffect) notifyUi();
            });
            profileCount();
            if (mPrefs.contains(KEY_DS_ON)) {
                setDsOn(mPrefs.getBoolean(KEY_DS_ON, false));
            }
        } catch (RuntimeException e) {
            releaseEffect();
            if (++mCreateAttempts <= MAX_CREATE_ATTEMPTS) {
                mHandler.postDelayed(mCreateEffect, CREATE_RETRY_DELAY_MS);
            } else {
                Log.w(TAG, "DAP unavailable", e);
            }
        }
        notifyUi();
    }

    private void releaseEffect() {
        if (mEffect != null) {
            try {
                mEffect.release();
            } catch (RuntimeException e) {
                Log.w(TAG, "release: " + e);
            }
            mEffect = null;
        }
    }

    // All effect access, including recovery, is serialized on the audio worker.
    interface Read { Runnable load(); }

    void submit(Runnable change, Read read, Runnable unavailable, Runnable rejected) {
        mHandler.post(() -> {
            if (change != null) {
                try {
                    profileCount();
                    change.run();
                } catch (RuntimeException e) {
                    Log.w(TAG, "DAP change rejected", e);
                    mUi.post(rejected);
                }
            }
            try {
                mUi.post(mEffect == null ? unavailable : read.load());
            } catch (RuntimeException e) {
                Log.w(TAG, "Cannot read DAP", e);
                mUi.post(unavailable);
            }
        });
    }

    int profileCount() {
        if (mEffect == null || !mEffect.hasControl()) {
            throw new IllegalStateException("No DAP control");
        }
        int count = mEffect.getProfileCount();
        if (count <= 0) throw new IllegalStateException("Invalid profile count");
        return count;
    }

    boolean isDsOn() {
        return mEffect.isDsOn();
    }

    private boolean supported(int profile) {
        for (int id : PROFILES) {
            if (id == profile) return profile < profileCount();
        }
        return false;
    }

    void setDsOn(boolean on) {
        mEffect.setDsOn(on);
        mPrefs.edit().putBoolean(KEY_DS_ON, on).apply();
        if (on) {
            int profile = mPrefs.getInt(KEY_PROFILE, -1);
            if (supported(profile)) {
                try {
                    setActiveProfile(profile);
                } catch (RuntimeException e) {
                    // A rejected optional profile must not prevent disabling the effect.
                    Log.w(TAG, "Could not restore saved mode", e);
                }
            }
        }
    }

    int getActiveProfile() {
        return mEffect.activeProfile();
    }

    void setActiveProfile(int profile) {
        if (!isDsOn() || !supported(profile)) throw new IllegalStateException("Invalid mode");
        mEffect.setActiveProfile(profile);
        mPrefs.edit().putInt(KEY_PROFILE, profile).putBoolean(KEY_DS_ON, true).apply();
        if (mPrefs.contains(graphicEqualizerPresetKey(profile))) {
            try {
                applyGraphicEqualizerGains(profile, getActiveGraphicEqualizerGains(profile));
            } catch (RuntimeException e) {
                Log.w(TAG, "Could not restore saved EQ", e);
            }
        }
    }

    boolean canEdit(int profile) {
        return supported(profile) && isDsOn() && getActiveProfile() == profile;
    }

    /** Returns the saved custom curve in quarter-decibel units. */
    public int[] getGraphicEqualizerGains(int profile) {
        int[] gains = new int[GRAPHIC_EQUALIZER_CONTROL_COUNT];
        String encoded = mPrefs.getString(graphicEqualizerKey(profile), "");
        if (encoded.isEmpty()) return gains;

        String[] values = encoded.split(",", -1);
        if (values.length != GRAPHIC_EQUALIZER_CONTROL_COUNT) {
            Log.w(TAG, "Ignoring graphic equalizer curve with " + values.length
                    + " controls");
            return gains;
        }
        try {
            for (int i = 0; i < values.length; i++) {
                gains[i] = clampQuarterDb(Integer.parseInt(values[i]));
            }
        } catch (NumberFormatException e) {
            Log.w(TAG, "Ignoring malformed graphic equalizer curve", e);
            return new int[GRAPHIC_EQUALIZER_CONTROL_COUNT];
        }
        return gains;
    }

    public int getGraphicEqualizerPreset(int profile) {
        return mPrefs.getInt(graphicEqualizerPresetKey(profile), 0);
    }

    public int[] getActiveGraphicEqualizerGains(int profile) {
        int preset = getGraphicEqualizerPreset(profile);
        return preset == 0 ? getGraphicEqualizerGains(profile)
                : getGraphicEqualizerPresetGains(preset);
    }

    public int[] getGraphicEqualizerPresetGains(int preset) {
        if (preset < 0 || preset >= GRAPHIC_EQUALIZER_PRESET_COUNT) {
            throw new IllegalArgumentException("Invalid graphic equalizer preset " + preset);
        }
        return GRAPHIC_EQUALIZER_PRESET_GAINS[preset].clone();
    }

    public void setGraphicEqualizerPreset(int profile, int preset) {
        int[] gains = preset == 0 ? getGraphicEqualizerGains(profile)
                : getGraphicEqualizerPresetGains(preset);
        applyGraphicEqualizerGains(profile, gains);
        mPrefs.edit()
                .putInt(graphicEqualizerPresetKey(profile), preset)
                .putInt(KEY_PROFILE, profile).putBoolean(KEY_DS_ON, true)
                .apply();
    }

    public void setGraphicEqualizerGains(int profile, int[] gains) {
        int[] clamped = clampGains(gains);
        StringBuilder encoded = new StringBuilder();
        for (int i = 0; i < clamped.length; i++) {
            if (i > 0) encoded.append(',');
            encoded.append(clamped[i]);
        }
        applyGraphicEqualizerGains(profile, clamped);
        mPrefs.edit()
                .putString(graphicEqualizerKey(profile), encoded.toString())
                .putInt(graphicEqualizerPresetKey(profile), 0)
                .putInt(KEY_PROFILE, profile).putBoolean(KEY_DS_ON, true)
                .apply();
    }

    // MiSound sets only GraphicEqualizerBandGains. The stock tuning enables GEQ
    // for all endpoints; the profile applies to both speakers and headphones.
    private void applyGraphicEqualizerGains(int profile, int[] gains) {
        if (!canEdit(profile)) throw new IllegalStateException("Mode changed");
        mEffect.setGains(profile, toDapGains(gains));
    }

    private static int[] toDapGains(int[] quarterDbGains) {
        int[] dapGains = new int[20];
        for (int i = 0; i < quarterDbGains.length; i++) {
            int gain = clampQuarterDb(quarterDbGains[i]);
            int dapBand = i * 2;
            dapGains[dapBand] = gain * 4;
            if (i > 0) {
                dapGains[dapBand - 1] = (quarterDbGains[i - 1] + gain) * 2;
            }
        }
        dapGains[19] = dapGains[18];

        int sum = 0;
        for (int gain : dapGains) sum += gain;
        int average = sum / dapGains.length;
        for (int i = 0; i < dapGains.length; i++) {
            dapGains[i] -= average;
        }
        return dapGains;
    }

    private static int clampQuarterDb(int value) {
        return Math.max(GRAPHIC_EQUALIZER_MIN_QUARTER_DB,
                Math.min(GRAPHIC_EQUALIZER_MAX_QUARTER_DB, value));
    }

    private static int[] clampGains(int[] gains) {
        if (gains.length != GRAPHIC_EQUALIZER_CONTROL_COUNT) {
            throw new IllegalArgumentException("Expected " + GRAPHIC_EQUALIZER_CONTROL_COUNT
                    + " graphic equalizer controls");
        }
        int[] clamped = new int[GRAPHIC_EQUALIZER_CONTROL_COUNT];
        for (int i = 0; i < gains.length; i++) {
            clamped[i] = clampQuarterDb(gains[i]);
        }
        return clamped;
    }

    private static String graphicEqualizerKey(int profile) {
        return "p" + profile + "_" + KEY_GRAPHIC_EQUALIZER_GAINS;
    }

    private static String graphicEqualizerPresetKey(int profile) {
        return "p" + profile + "_" + KEY_GRAPHIC_EQUALIZER_PRESET;
    }
}
