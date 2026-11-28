package com.gtmodstudio.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

public final class ProjectSession {

    private static final String PREFS = "gt_mod_project";
    private static final String KEY_URI = "selected_uri";
    private static final String KEY_FOLDER = "is_folder";
    private static final String KEY_NAME = "display_name";

    private ProjectSession() {}

    public static void saveSelection(
            Activity activity,
            Intent result,
            Uri uri,
            boolean isFolder,
            String displayName) {

        int flags = result.getFlags()
                & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);

        try {
            activity.getContentResolver()
                    .takePersistableUriPermission(uri, flags);
        } catch (SecurityException | IllegalArgumentException ignored) {
            // Some providers do not support persistent permissions.
        }

        SharedPreferences prefs = activity.getSharedPreferences(
                PREFS, Context.MODE_PRIVATE);

        prefs.edit()
                .putString(KEY_URI, uri.toString())
                .putBoolean(KEY_FOLDER, isFolder)
                .putString(KEY_NAME, displayName)
                .apply();
    }

    public static Uri getUri(Context context) {
        String value = context.getSharedPreferences(
                PREFS, Context.MODE_PRIVATE)
                .getString(KEY_URI, null);

        return value == null ? null : Uri.parse(value);
    }

    public static boolean isFolder(Context context) {
        return context.getSharedPreferences(
                PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_FOLDER, false);
    }

    public static String getName(Context context) {
        return context.getSharedPreferences(
                PREFS, Context.MODE_PRIVATE)
                .getString(KEY_NAME, "No project selected");
    }

    public static boolean hasSelection(Context context) {
        return getUri(context) != null;
    }

    public static void clear(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply();
    }
}
