// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0
package me.sandai.charging;

import android.content.Context;
import android.os.BatteryManager;

import java.io.IOException;

import me.sandai.charging.control.ChargingControls;

final class WirelessSharing {
    private static final String MODE = "reverse_chg_mode";
    private static final int RESERVE = 20;

    private WirelessSharing() {}

    static boolean isEnabled() throws IOException {
        return ChargingControls.isEnabled(MODE);
    }

    static Boolean canShare(Context context) {
        return canShare(context.getSystemService(BatteryManager.class)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY));
    }

    static Boolean canShare(int level) {
        if (level < 0 || level > 100) return null;
        return level > RESERVE;
    }

    static void setEnabled(Context context, boolean enabled) throws IOException {
        if (enabled && !Boolean.TRUE.equals(canShare(context))) {
            throw new IOException("Battery reserve");
        }
        ChargingControls.setEnabled(MODE, enabled);
    }

    static int transferSummary() throws IOException {
        // The mode only arms the coil. MCA's reverse_charge_state reports actual transfer.
        switch (ChargingControls.read("reverse_chg_state")) {
            case 4: // TRANSFER
                return R.string.transferring;
            case 0: // OPEN
            case 5: // WAITPING
                return R.string.waiting;
            case 1: // TIMEOUT
            case 2: // ENDTRANS
            case 3: // FORWARD
                return R.string.not_transferring;
            default:
                return R.string.unknown_transfer;
        }
    }
}
