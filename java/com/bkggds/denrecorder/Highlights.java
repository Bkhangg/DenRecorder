package com.bkggds.denrecorder;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The moments marked while recording ("this was the good part"). A marker is
 * only a number: where in the video it lands, in milliseconds. It is kept under
 * the video's file name, so the recording list can offer to cut around it long
 * after the recording ended.
 *
 * Nothing here runs during a recording: the service holds the numbers in
 * memory and writes them once, when the file is closed.
 */
final class Highlights {

    private static final String PREFS = "highlights";

    private Highlights() { }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Stores the markers of one video, oldest moment first. */
    static synchronized void save(Context context, String fileName, long[] marks) {
        if (fileName == null || fileName.isEmpty()) return;
        if (marks == null || marks.length == 0) {
            prefs(context).edit().remove(fileName).apply();
            return;
        }
        StringBuilder out = new StringBuilder(marks.length * 8);
        for (long mark : marks) {
            if (mark < 0) continue;
            if (out.length() > 0) out.append(',');
            out.append(mark);
        }
        prefs(context).edit().putString(fileName, out.toString()).apply();
    }

    /** The marked moments of a video; empty when it has none. */
    static long[] get(Context context, String fileName) {
        if (fileName == null || fileName.isEmpty()) return new long[0];
        String raw = prefs(context).getString(fileName, "");
        if (raw == null || raw.isEmpty()) return new long[0];
        String[] parts = raw.split(",");
        long[] out = new long[parts.length];
        int n = 0;
        for (String part : parts) {
            try {
                long value = Long.parseLong(part.trim());
                if (value >= 0) out[n++] = value;
            } catch (NumberFormatException ignored) { }
        }
        if (n == out.length) return out;
        long[] trimmed = new long[n];
        System.arraycopy(out, 0, trimmed, 0, n);
        return trimmed;
    }

    static int count(Context context, String fileName) {
        return get(context, fileName).length;
    }

    static void clear(Context context, String fileName) {
        if (fileName == null || fileName.isEmpty()) return;
        prefs(context).edit().remove(fileName).apply();
    }
}
