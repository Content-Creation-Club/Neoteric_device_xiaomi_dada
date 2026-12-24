// SPDX-License-Identifier: Apache-2.0
package me.sandai.scheduling;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import java.util.Objects;

/** Same-UID display clients can observe the current app without registering another task listener. */
public final class ForegroundProvider extends ContentProvider {
    private static final Uri URI = Uri.parse("content://me.sandai.scheduling.foreground");
    private static volatile Bundle snapshot = Bundle.EMPTY;

    static void publish(Context context, String pkg, boolean game) {
        Bundle previous = snapshot;
        if (Objects.equals(previous.getString("package"), pkg)
                && previous.getBoolean("game") == game && previous != Bundle.EMPTY) return;
        Bundle next = new Bundle();
        next.putString("package", pkg);
        next.putBoolean("game", game);
        snapshot = next;
        context.getContentResolver().notifyChange(URI, null, 0);
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        return "current".equals(method) ? new Bundle(snapshot) : null;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args,
            String order) { throw new UnsupportedOperationException(); }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
        throw new UnsupportedOperationException();
    }
}
