// SPDX-License-Identifier: Apache-2.0
package me.sandai.scheduling;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;

/** Android I/O for the single AppProfiles worker. */
final class ThermalSession extends SconfigWriter {
    private static final String NODE = "/sys/class/thermal/thermal_message/sconfig";
    private final SharedPreferences state;

    ThermalSession(Context context) {
        this(context.getSharedPreferences("thermal_session", Context.MODE_PRIVATE),
                Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1));
    }

    private ThermalSession(SharedPreferences state, int boot) {
        super(boot, new State(state.getInt("boot", -1), state.getInt("previous", -1),
                state.getInt("applied", -1)));
        this.state = state;
    }

    static Integer current() {
        return parse(readNode());
    }

    private static String readNode() {
        try (BufferedReader reader = new BufferedReader(new FileReader(NODE), 512)) {
            return reader.readLine();
        } catch (IOException | SecurityException e) {
            return null;
        }
    }

    @Override String read() {
        return readNode();
    }

    @Override boolean writable() {
        return new File(NODE).canWrite();
    }

    @Override boolean write(byte[] data) {
        try (FileOutputStream out = new FileOutputStream(NODE)) {
            out.write(data);
            return true;
        } catch (IOException | SecurityException e) {
            Log.w("ThermalSession", "Cannot write sconfig", e);
            return false;
        }
    }

    @Override boolean save(State next) {
        SharedPreferences.Editor editor = state.edit().clear();
        if (next != null) {
            editor.putInt("boot", next.boot());
            if (!next.yielded()) {
                editor.putInt("previous", next.previous()).putInt("applied", next.applied());
            }
        }
        // Do not acknowledge a hand-off while an old owner's state is still queued on disk.
        return editor.commit();
    }
}
