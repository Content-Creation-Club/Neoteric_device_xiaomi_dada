/*
 * Copyright (C) 2026 YorokobiMaster
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.dolby;

import android.media.audiofx.AudioEffect;

import java.util.UUID;

/**
 * Client for the Dolby DAP audio effect shipped in the stock vendor
 * (libhwdapaidl.so, implementation UUID 9d4921da-8225-4f29-aefa-39537a04bcaa).
 *
 * Wire protocol recovered from stock MiSound (com.miui.misound): raw
 * AudioEffect parameters, little-endian int32 payloads.
 */
public class DolbyAudioEffect extends AudioEffect {

    private static final UUID EFFECT_TYPE_DAP =
            UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa");

    private static final int OPERATION = 5;

    // Global parameters.
    private static final int PARAM_DS_ON = 0x00000000;
    private static final int PARAM_PROFILE_COUNT = 0x03000000;
    private static final int PARAM_ACTIVE_PROFILE = 0x0a000000;
    private static final int PARAM_PROFILE_SETTINGS = 0x01000000;
    public static final int DAP_PARAM_GRAPHIC_EQUALIZER_GAINS = 110;

    public DolbyAudioEffect() {
        super(EFFECT_TYPE_NULL, EFFECT_TYPE_DAP, 0, 0);
    }

    private static int bytesToInt(byte[] buf, int off) {
        return (buf[off] & 0xff) | ((buf[off + 1] & 0xff) << 8)
                | ((buf[off + 2] & 0xff) << 16) | ((buf[off + 3] & 0xff) << 24);
    }

    private static int intToBytes(int value, byte[] buf, int off) {
        buf[off] = (byte) (value & 0xff);
        buf[off + 1] = (byte) ((value >>> 8) & 0xff);
        buf[off + 2] = (byte) ((value >>> 16) & 0xff);
        buf[off + 3] = (byte) ((value >>> 24) & 0xff);
        return 4;
    }

    private int getIntParam(int param) {
        byte[] buf = new byte[12];
        intToBytes(param, buf, 0);
        int size = getParameter(param + OPERATION, buf);
        if (size < Integer.BYTES) throw new IllegalStateException("DAP reply: " + size);
        return bytesToInt(buf, 0);
    }

    boolean isDsOn() {
        int on = getIntParam(PARAM_DS_ON);
        if (on != 0 && on != 1) throw new IllegalStateException("Invalid DAP state");
        return on == 1 && getEnabled();
    }

    int activeProfile() {
        return getIntParam(PARAM_ACTIVE_PROFILE);
    }

    private void setIntParam(int param, int value) {
        byte[] buf = new byte[12];
        int off = intToBytes(param, buf, 0);
        off += intToBytes(1, buf, off);
        intToBytes(value, buf, off);
        checkStatus(setParameter(OPERATION, buf));
    }

    public void setDsOn(boolean on) {
        setIntParam(PARAM_DS_ON, on ? 1 : 0);
        checkStatus(setEnabled(on));
        if (getIntParam(PARAM_DS_ON) != (on ? 1 : 0) || getEnabled() != on) {
            throw new IllegalStateException("DAP enable mismatch");
        }
    }

    public int getProfileCount() {
        return getIntParam(PARAM_PROFILE_COUNT);
    }

    public void setActiveProfile(int profile) {
        setIntParam(PARAM_ACTIVE_PROFILE, profile);
        if (activeProfile() != profile) throw new IllegalStateException("DAP profile mismatch");
    }

    void setGains(int profile, int[] values) {
        byte[] buf = new byte[(values.length + 4) * 4];
        int off = intToBytes(PARAM_PROFILE_SETTINGS, buf, 0);
        off += intToBytes(values.length + 1, buf, off);
        off += intToBytes(profile, buf, off);
        off += intToBytes(DAP_PARAM_GRAPHIC_EQUALIZER_GAINS, buf, off);
        for (int value : values) {
            off += intToBytes(value, buf, off);
        }
        checkStatus(setParameter(OPERATION, buf));
    }
}
