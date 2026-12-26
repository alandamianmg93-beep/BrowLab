package com.browlab.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Stores only the derived facial profile (normalized landmarks and measurements).
 * Camera frames, photos and videos are deliberately never accepted or persisted here.
 */
public final class FacialProfileStore {
    private static final String PREFS_NAME = "browlab_facial_profile";
    private static final String PROFILE_KEY = "profile_json";
    private static final int SCHEMA_VERSION = 1;

    private FacialProfileStore() { }

    /**
     * Save a derived profile as JSON. The caller must provide landmark/measurement data only,
     * never image or video bytes. The profile is stored in the app's private preferences.
     */
    public static boolean save(Context context, JSONObject derivedProfile) {
        if (context == null || derivedProfile == null) return false;
        try {
            JSONObject envelope = new JSONObject();
            envelope.put("schemaVersion", SCHEMA_VERSION);
            envelope.put("savedAtEpochMs", System.currentTimeMillis());
            envelope.put("profile", derivedProfile);
            return preferences(context).edit()
                    .putString(PROFILE_KEY, envelope.toString())
                    .commit();
        } catch (JSONException exception) {
            return false;
        }
    }

    /** Returns the saved derived profile, or null when no valid profile exists. */
    public static JSONObject load(Context context) {
        if (context == null) return null;
        String raw = preferences(context).getString(PROFILE_KEY, null);
        if (raw == null || raw.isEmpty()) return null;
        try {
            JSONObject envelope = new JSONObject(raw);
            if (envelope.optInt("schemaVersion", -1) != SCHEMA_VERSION) return null;
            JSONObject profile = envelope.optJSONObject("profile");
            return profile == null ? null : profile;
        } catch (JSONException exception) {
            return null;
        }
    }

    public static boolean exists(Context context) {
        return load(context) != null;
    }

    /** Permanently removes the locally stored facial profile. */
    public static boolean delete(Context context) {
        if (context == null) return false;
        return preferences(context).edit().remove(PROFILE_KEY).commit();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
