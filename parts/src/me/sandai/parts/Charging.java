// SPDX-License-Identifier: Apache-2.0
package me.sandai.parts;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

/** Xiaomi MiCharge V2. Each smart_chg command updates one vote, not the whole mask. */
final class Charging {
    private static final String HAL = "vendor.xiaomi.hardware.micharge.IMiCharge";
    private static final int GET_PATH = 18, SET_PATH = 43;
    private static final int FLAG_PRIVATE_VENDOR = 0x10000000;
    private static final String SMART = "smart_chg", REVERSE = "reverse_chg_mode";
    private static final int RESERVE = 20;
    static final int LIMIT = 1 << 4, BYPASS = 1 << 10;
    static final String LIMIT_KEY = "limit80";

    private static int path(String name, Integer value) throws RemoteException {
        IBinder service = ServiceManager.checkService(HAL + "/default");
        if (service == null) throw new RemoteException("MiCharge unavailable");
        Parcel data = Parcel.obtain(service);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(HAL);
            data.writeString(name);
            if (value != null) data.writeString(value.toString());
            if (!service.transact(value == null ? GET_PATH : SET_PATH, data, reply,
                    FLAG_PRIVATE_VENDOR)) throw new RemoteException(name);
            reply.readException();
            if (value != null) {
                int status = reply.readInt();
                if (status < 0) throw new RemoteException(name + ": " + status);
                return status;
            }
            String result = reply.readString();
            if (result == null) throw new RemoteException(name);
            int state = Integer.decode(result.trim());
            if (state < 0) throw new RemoteException(name + ": " + state);
            return state;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    static int votes() throws RemoteException { return path(SMART, null); }

    static void setVote(int mode, boolean enabled) throws RemoteException {
        if (mode != LIMIT && mode != BYPASS) throw new IllegalArgumentException();
        int command = mode | (enabled ? 1 : 0);
        if (mode == LIMIT && enabled) command |= 80 << 16;
        path(SMART, command);
        int mask = votes();
        if ((mask & 1) != 0 || ((mask & mode) != 0) != enabled) {
            throw new RemoteException("MCA rejected vote " + mode);
        }
    }

    static boolean reverse() throws RemoteException {
        int value = path(REVERSE, null);
        if (value > 1) throw new RemoteException("Invalid reverse charging mode");
        return value == 1;
    }

    static boolean transferring() throws RemoteException {
        return path("reverse_chg_state", null) == 4; // REVERSE_STATE_TRANSFER
    }

    static boolean canShare(Context context) {
        int level = context.getSystemService(BatteryManager.class)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        return level > RESERVE && level <= 100;
    }

    static void setReverse(Context context, boolean enabled) throws RemoteException {
        if (enabled && !canShare(context)) throw new RemoteException("Battery reserve");
        path(REVERSE, enabled ? 1 : 0);
        if (reverse() != enabled) throw new RemoteException("Reverse charging request rejected");
    }

    static void watchBattery(PartsApplication app) {
        app.registerReceiver(new BroadcastReceiver() {
            private int lastLevel = -1;

            @Override public void onReceive(Context context, Intent intent) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                if (level < 0 || level == lastLevel) return;
                lastLevel = level;
                if (canShare(app)) return;
                try {
                    if (reverse()) setReverse(app, false);
                } catch (RuntimeException | RemoteException e) {
                    Log.w(PartsApplication.TAG, "Cannot check power sharing", e);
                }
            }
        }, new IntentFilter(Intent.ACTION_BATTERY_CHANGED), null, app.worker);
    }

    static void restore(SharedPreferences prefs) {
        // Reverse charging and smart bypass are session requests, never replay them at boot.
        if (!prefs.getBoolean(LIMIT_KEY, false)) return;
        try {
            setVote(LIMIT, true);
        } catch (RuntimeException | RemoteException e) {
            Log.w(PartsApplication.TAG, "Cannot restore charge limit", e);
        }
    }
}
