/*
 *  Copyright (C) 2011 Leonel Hernández Sandoval.
 *
 *  This program is free software; you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation; either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program; if not, write to the Free Software
 *  Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 */

package org.kde.necessitas.mucephi.android_xcas;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import org.kde.necessitas.mucephi.android_xcas.adapteroperations.HolderOperation;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Persists the current session so it survives process death without requiring
 * {@code WRITE_EXTERNAL_STORAGE} permissions.
 *
 * Each input string and its pretty-print bitmap (PNG bytes) are stored in a
 * single {@link SharedPreferences} entry as a Base64 encoded Java-serialized
 * list. Capacity is capped so storage cannot grow unbounded.
 */
public final class SessionPersistence {

    private static final String TAG = "SessionPersistence";
    private static final String KEY_ENTRIES = "current_session_entries_v2";
    private static final String KEY_ENTRIES_V1 = "current_session_entries_v1";
    private static final int MAX_ENTRIES = 200;
    /** Cap on the Base64 payload stored in the single prefs string, so a
     *  long session cannot balloon SharedPreferences to tens of MB. */
    static final int MAX_ENCODED_BYTES = 8 * 1024 * 1024;
    /** Visible for the regression test (kept in sync with the cap above). */
    static final int MAX_ENCODED_BYTES_FOR_TEST = MAX_ENCODED_BYTES;

    private static SessionPersistence instance;

    private final SharedPreferences prefs;

    private SessionPersistence(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(AppSpace.PREFS_XCASPAD, Context.MODE_PRIVATE);
    }

    public static synchronized SessionPersistence get(Context context) {
        if (instance == null) {
            instance = new SessionPersistence(context);
        }
        return instance;
    }

    /**
     * Snapshot of a single entry, suitable for serialization.
     */
    public static class Entry implements Serializable {
        private static final long serialVersionUID = 1L;

        public String input;
        public String output;
        public byte[] bitmap;
        public byte[] outputBitmap;

        public Entry() {
        }

        public Entry(String input, String output, byte[] bitmap) {
            this.input = input;
            this.output = output;
            this.bitmap = bitmap;
        }

        public Entry(String input, String output, byte[] bitmap, byte[] outputBitmap) {
            this(input, output, bitmap);
            this.outputBitmap = outputBitmap;
        }
    }

    public synchronized void save(List<HolderOperation> operations) {
        if (operations == null || operations.isEmpty()) {
            prefs.edit().remove(KEY_ENTRIES).remove(KEY_ENTRIES_V1).apply();
            return;
        }

        // Snapshot first: the caller's list may be mutated concurrently
        // (background .cas load, swipe-remove) while we iterate.
        List<HolderOperation> snapshot = new ArrayList<>(operations);
        List<Entry> entries = new ArrayList<>();
        int start = Math.max(0, snapshot.size() - MAX_ENTRIES);
        for (int i = start; i < snapshot.size(); i++) {
            HolderOperation op = snapshot.get(i);
            if (op == null) {
                continue;
            }
            entries.add(new Entry(
                    op.getStrInput(),
                    op.getStrOutput(),
                    flatten(op.getBmpInput()),
                    flatten(op.getBmpOutput())));
        }

        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ObjectOutputStream out = new ObjectOutputStream(bytes);
            out.writeObject(entries);
            out.close();
            String encoded = Base64.encodeToString(bytes.toByteArray(), Base64.DEFAULT);
            // Drop oldest entries until the payload fits the byte budget.
            while (encoded.length() > MAX_ENCODED_BYTES && entries.size() > 1) {
                entries.remove(0);
                bytes.reset();
                ObjectOutputStream trimmed = new ObjectOutputStream(bytes);
                trimmed.writeObject(new ArrayList<>(entries));
                trimmed.close();
                encoded = Base64.encodeToString(bytes.toByteArray(), Base64.DEFAULT);
            }
            if (encoded.length() > MAX_ENCODED_BYTES && entries.size() == 1) {
                // Single entry too large with bitmaps: keep the text, drop
                // the images rather than abandoning the save (which would
                // leave a stale previous session in prefs).
                Entry only = entries.get(0);
                entries.clear();
                entries.add(new Entry(only.input, only.output, null, null));
                bytes.reset();
                ObjectOutputStream textOnly = new ObjectOutputStream(bytes);
                textOnly.writeObject(new ArrayList<>(entries));
                textOnly.close();
                encoded = Base64.encodeToString(bytes.toByteArray(), Base64.DEFAULT);
            }
            if (encoded.length() > MAX_ENCODED_BYTES) {
                Log.w(TAG, "session payload exceeds budget; not persisting");
                return;
            }
            prefs.edit()
                    .putString(KEY_ENTRIES, encoded)
                    .remove(KEY_ENTRIES_V1)
                    .apply();
        } catch (Exception e) {
            Log.e(TAG, "save failed", e);
        }
    }

    @SuppressWarnings("unchecked")
    public synchronized List<Entry> restore() {
        String encoded = prefs.getString(KEY_ENTRIES, null);
        boolean legacy = false;
        if (encoded == null) {
            encoded = prefs.getString(KEY_ENTRIES_V1, null);
            legacy = encoded != null;
        }
        if (encoded == null) {
            return null;
        }
        try {
            byte[] bytes = Base64.decode(encoded, Base64.DEFAULT);
            java.io.ObjectInputStream in = new java.io.ObjectInputStream(
                    new java.io.ByteArrayInputStream(bytes));
            Object obj = in.readObject();
            in.close();
            if (obj instanceof List) {
                List<?> raw = (List<?>) obj;
                List<Entry> list = new ArrayList<>();
                for (Object element : raw) {
                    if (element instanceof Entry) {
                        list.add((Entry) element);
                    }
                }
                // Only accept the payload if every element was an Entry;
                // a foreign/corrupt list must not be silently truncated.
                if (list.size() != raw.size()) {
                    Log.w(TAG, "restore payload has foreign types; clearing");
                    prefs.edit().remove(KEY_ENTRIES).remove(KEY_ENTRIES_V1).apply();
                    return null;
                }
                if (legacy) {
                    // Migrate old key to v2 on first successful read.
                    prefs.edit().putString(KEY_ENTRIES, encoded).remove(KEY_ENTRIES_V1).apply();
                }
                return list.isEmpty() ? null : list;
            }
            // Payload decoded but is not a List: drop the corrupt entry so it
            // is not re-decoded on every launch.
            prefs.edit().remove(KEY_ENTRIES).remove(KEY_ENTRIES_V1).apply();
        } catch (Exception e) {
            Log.w(TAG, "restore failed; clearing corrupted entry", e);
            prefs.edit().remove(KEY_ENTRIES).remove(KEY_ENTRIES_V1).apply();
        }
        return null;
    }

    public synchronized void clear() {
        prefs.edit().remove(KEY_ENTRIES).remove(KEY_ENTRIES_V1).apply();
    }

    private static byte[] flatten(android.graphics.Bitmap bmp) {
        if (bmp == null) {
            return null;
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    || out.size() == 0) {
                return null;
            }
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    public static Map<String, Object> describe(List<Entry> entries) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("size", entries == null ? 0 : entries.size());
        return meta;
    }
}
