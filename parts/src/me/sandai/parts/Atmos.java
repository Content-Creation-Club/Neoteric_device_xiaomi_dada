// SPDX-License-Identifier: Apache-2.0
package me.sandai.parts;

import android.content.SharedPreferences;
import android.media.audiofx.AudioEffect;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.UUID;

/** Global hardware DAP, as exposed by the sun audio effects configuration and MiSound. */
final class Atmos {
    static final String ENABLED = "atmos", PROFILE = "atmos_profile";
    static final int[] PROFILES = {0, 1, 2, 8}; // Dynamic, Movie, Music, Voice
    private static final UUID DAP = UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa");
    private static final int COMMAND = 5, ON = 0, COUNT = 0x03000000, ACTIVE = 0x0a000000;
    private AudioEffect effect;

    private AudioEffect control() {
        if (effect == null) effect = new AudioEffect(AudioEffect.EFFECT_TYPE_NULL, DAP, 0, 0);
        if (!effect.hasControl()) throw new IllegalStateException("No DAP control");
        return effect;
    }

    private int read(int parameter) {
        ByteBuffer buf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(parameter);
        int size = control().getParameter(parameter | COMMAND, buf.array());
        if (size < Integer.BYTES) throw new IllegalStateException("DAP reply: " + size);
        return buf.getInt(0);
    }

    private void write(int parameter, int value) {
        byte[] data = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(parameter).putInt(1).putInt(value).array();
        AudioEffect dap = control();
        dap.checkStatus(dap.setParameter(COMMAND, data));
    }

    boolean enabled() {
        int state = read(ON);
        if (state != 0 && state != 1) throw new IllegalStateException("Invalid DAP state");
        return state == 1 && control().getEnabled();
    }

    int count() { return read(COUNT); }
    int profile() { return read(ACTIVE); }

    void setEnabled(boolean enabled) {
        write(ON, enabled ? 1 : 0);
        AudioEffect dap = control();
        dap.checkStatus(dap.setEnabled(enabled));
        if (read(ON) != (enabled ? 1 : 0) || control().getEnabled() != enabled) {
            throw new IllegalStateException("DAP enable mismatch");
        }
    }

    void setProfile(int profile) {
        if (profile < 0 || profile >= count()) throw new IllegalArgumentException("DAP profile");
        write(ACTIVE, profile);
        if (profile() != profile) throw new IllegalStateException("DAP profile mismatch");
    }

    void release() {
        if (effect != null) effect.release();
        effect = null;
    }

    void restore(SharedPreferences prefs) {
        if (!prefs.contains(ENABLED)) return;
        try {
            boolean enabled = prefs.getBoolean(ENABLED, false);
            setEnabled(enabled);
            if (enabled && prefs.contains(PROFILE)) setProfile(prefs.getInt(PROFILE, 0));
        } catch (RuntimeException e) {
            release();
            Log.w(PartsApplication.TAG, "Cannot restore DAP", e);
        }
    }
}
