/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.utils.ComponentUtils;

public final class TouchUtils {

    static final String KEY_GAME_MODE = "touch_game_mode";
    static final String KEY_GLOVE_MODE = "touch_glove_mode";

    static final int MODE_GAME = 0;
    static final int MODE_GLOVE = 101;

    /** A touch mode that is backed by an integer preference. */
    static final class Tunable {
        final String key;
        final int mode;
        Integer previous;
        Integer applied;
        boolean yielded;

        Tunable(String key, int mode) {
            this.key = key;
            this.mode = mode;
        }

        void update(TouchFeature touch, Integer desired) {
            if (desired == null) yielded = false;
            if (yielded) return;
            if (desired == null && applied == null) return;
            TouchFeature.ModeRange range = touch.getModeRange(mode);
            if (range == null) return;
            if (applied != null && range.current != applied) {
                yielded = desired != null;
                previous = applied = null;
                return;
            }
            if (desired == null) {
                if (touch.setModeValue(mode, previous)) previous = applied = null;
            } else if (range.current != desired && touch.setModeValue(mode, desired)) {
                if (previous == null) previous = range.current;
                applied = desired;
            }
        }
    }

    final Tunable[] gameTunables = {
        new Tunable("touch_up_threshold", 2),
        new Tunable("touch_tolerance", 3),
        new Tunable("touch_aim_sensitivity", 4),
        new Tunable("touch_tap_stability", 5),
    };
    static final String EDGE_KEY = "touch_edge_suppression";
    static final int EDGE_MODE = 7;
    private boolean ownsGame;
    private boolean yielded;

    static boolean supportsSwitch(TouchFeature touch, int mode) {
        TouchFeature.ModeRange range = touch.getModeRange(mode);
        return range != null && range.min == 0 && range.max == 1;
    }

    public static void onBootCompleted(Context context) {
        boolean supported = TouchFeature.isSupported();
        ComponentUtils.setComponentEnabled(context, TouchActivity.class, supported);
        if (supported) TouchFeature.getInstance(context).restore();
    }

    static void applySavedSettings(Context context, TouchFeature touch) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        if (prefs.contains(KEY_GLOVE_MODE) && supportsSwitch(touch, MODE_GLOVE)) {
            touch.setModeValue(MODE_GLOVE, prefs.getBoolean(KEY_GLOVE_MODE, false) ? 1 : 0);
        }
        if (prefs.contains(EDGE_KEY)) {
            try {
                touch.setModeValue(EDGE_MODE, Integer.parseInt(prefs.getString(EDGE_KEY, null)));
            } catch (NumberFormatException ignored) {
                // Ignore an invalid saved value rather than overwriting the panel default.
            }
        }
    }

    public boolean needsRelease() { return ownsGame; }

    /** Only the app-profile worker may enter or leave game mode. */
    public void updateGameMode(Context context, boolean game) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        boolean enable = game && prefs.getBoolean(KEY_GAME_MODE, false);
        if (!enable) yielded = false;
        if (yielded || (!enable && !ownsGame)) return;
        TouchFeature touch = TouchFeature.getInstance(context);
        TouchFeature.ModeRange range = touch.getModeRange(MODE_GAME);
        if (range == null || range.min != 0 || range.max != 1) return;
        if (ownsGame && range.current != 1) {
            ownsGame = false;
            yielded = enable;
            for (Tunable t : gameTunables) {
                t.previous = t.applied = null;
                t.yielded = false;
            }
            return;
        }
        if (!ownsGame) {
            if (range.current == 1 || !touch.setModeValue(MODE_GAME, 1)) return;
            ownsGame = true;
        }
        for (Tunable t : gameTunables) {
            t.update(touch, enable && prefs.contains(t.key) ? prefs.getInt(t.key, 0) : null);
        }
        if (!enable && touch.setModeValue(MODE_GAME, 0)) ownsGame = false;
    }
}
