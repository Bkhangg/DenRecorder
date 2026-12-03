package com.bkggds.denrecorder;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the recordings folder under a size the user picked: once the videos the
 * app made are over that limit, the oldest ones are removed until the rest fit.
 * It runs after a recording is saved, so the newest video is never touched and
 * the list on screen never loses a row under the user's finger.
 *
 * With the limit off (0) nothing here ever deletes anything.
 */
final class StorageGuard {

    /** The name every DenRecorder file starts with, the same as the list uses. */
    private static final String PREFIX = "DenRecorder_";

    private StorageGuard() { }

    static long capGb(Context context) {
        try {
            int gb = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                    .getInt("storageCapGb", 0);
            return gb < 0 ? 0 : gb;
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * Applies the picked limit. Returns how many videos were removed.
     * Call it off the UI thread: it reads and deletes MediaStore rows.
     */
    static int enforce(Context context) {
        long gb = capGb(context);
        if (gb <= 0) return 0;
        return enforce(context, gb * 1024L * 1024L * 1024L);
    }

    static int enforce(Context context, long capBytes) {
        if (capBytes <= 0) return 0;
        List<Row> rows = read(context);
        if (rows.size() < 2) return 0;
        long total = 0;
        for (Row row : rows) total += row.size;
        int removed = 0;
        // Oldest first, and one file always stays: a limit smaller than a single
        // recording must not wipe the video the user just made.
        for (int i = 0; i < rows.size() - 1 && total > capBytes; i++) {
            Row row = rows.get(i);
            try {
                if (context.getContentResolver().delete(row.uri, null, null) > 0) {
                    total -= row.size;
                    removed++;
                    Highlights.clear(context, row.name);
                }
            } catch (Exception ignored) { }
        }
        return removed;
    }

    /** The app's own videos, oldest first. */
    private static List<Row> read(Context context) {
        List<Row> rows = new ArrayList<>();
        Cursor cursor = null;
        try {
            Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
            String[] projection = new String[]{
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_ADDED
            };
            cursor = context.getContentResolver().query(collection, projection,
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?",
                    new String[]{PREFIX + "%"},
                    MediaStore.MediaColumns.DATE_ADDED + " ASC");
            while (cursor != null && cursor.moveToNext()) {
                long id = cursor.getLong(0);
                String name = cursor.getString(1);
                long size = cursor.getLong(2);
                if (name == null || !name.toLowerCase(java.util.Locale.US).endsWith(".mp4")) {
                    continue;
                }
                rows.add(new Row(ContentUris.withAppendedId(collection, id), name,
                        Math.max(0, size), cursor.getLong(3)));
            }
        } catch (Exception ignored) {
        } finally {
            try { if (cursor != null) cursor.close(); } catch (Exception ignored) { }
        }
        // DATE_ADDED has a one-second resolution, so two videos made a second
        // apart can swap places; the name carries the exact time.
        java.util.Collections.sort(rows, (a, b) -> {
            if (a.added != b.added) return Long.compare(a.added, b.added);
            return a.name.compareTo(b.name);
        });
        return rows;
    }

    private static final class Row {
        final Uri uri;
        final String name;
        final long size;
        final long added;

        Row(Uri uri, String name, long size, long added) {
            this.uri = uri;
            this.name = name;
            this.size = size;
            this.added = added;
        }
    }
}
