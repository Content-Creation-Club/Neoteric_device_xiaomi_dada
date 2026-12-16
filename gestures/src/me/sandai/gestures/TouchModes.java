// SPDX-License-Identifier: Apache-2.0
package me.sandai.gestures;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;

/** Primary touch panel, Xiaomi ITouchFeature V1. */
public final class TouchModes {
    private static final String DESCRIPTOR = "vendor.xiaomi.hw.touchfeature.ITouchFeature";
    private static final int GET_CURRENT = IBinder.FIRST_CALL_TRANSACTION;
    private static final int SET_MODE = IBinder.FIRST_CALL_TRANSACTION + 8;
    public static final int GAME = 0;

    private TouchModes() {}

    public static IBinder connect() throws RemoteException {
        IBinder remote = ServiceManager.checkService(DESCRIPTOR + "/default");
        if (remote == null) throw new RemoteException("TouchFeature not registered");
        return remote;
    }

    public static int read(IBinder remote, int mode) throws RemoteException {
        return transact(remote, GET_CURRENT, mode, 0);
    }

    public static void set(IBinder remote, int mode, boolean enabled) throws RemoteException {
        int status = transact(remote, SET_MODE, mode, enabled ? 1 : 0);
        if (status != 0) throw new RemoteException("mode " + mode + ": " + status);
    }

    private static int transact(IBinder remote, int code, int mode, int value) throws RemoteException {
        Parcel data = Parcel.obtain(remote);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(0); // touchId
            data.writeInt(mode);
            if (code == SET_MODE) data.writeInt(value);
            if (!remote.transact(code, data, reply, 0)) throw new RemoteException("TouchFeature " + code);
            reply.readException();
            return reply.readInt();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}
