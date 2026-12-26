package com.browlab.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * Stores only normalized facial landmarks and numeric measurements.
 * Image/video data and arbitrary metadata are rejected by the schema validator.
 */
public final class FacialProfileStore {
    private static final String PREFS_NAME = "browlab_facial_profile";
    private static final String PROFILE_KEY = "profile_json";
    private static final int SCHEMA_VERSION = 1;

    private FacialProfileStore() { }

    /**
     * Expected profile shape:
     * {
     *   "views": { "front": [[x,y,z], ...], "left45": [[x,y,z], ...], ... },
     *   "measurements": { "faceWidth": 0.0, "faceHeight": 0.0, ... }
     * }
     * Coordinates are normalized values. No strings, image bytes, or video data are accepted.
     */
    public static boolean save(Context context, JSONObject derivedProfile) {
        if (context == null || !isValidProfile(derivedProfile)) return false;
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

    private static boolean isValidProfile(JSONObject profile) {
        if (profile == null || profile.length() != 2
                || !profile.has("views") || !profile.has("measurements")) return false;

        JSONObject views = profile.optJSONObject("views");
        JSONObject measurements = profile.optJSONObject("measurements");
        if (views == null || measurements == null || views.length() == 0
                || measurements.length() == 0) return false;

        Iterator<String> viewNames = views.keys();
        while (viewNames.hasNext()) {
            JSONArray points = views.optJSONArray(viewNames.next());
            if (points == null || points.length() < 3) return false;
            for (int i = 0; i < points.length(); i++) {
                JSONArray point = points.optJSONArray(i);
                if (point == null || point.length() != 3) return false;
                for (int axis = 0; axis < 3; axis++) {
                    if (!isFiniteNumber(point.opt(axis))) return false;
                    double coordinate = point.optDouble(axis);
                    if (coordinate < -0.25 || coordinate > 1.25) return false;
                }
            }
        }

        Iterator<String> metricNames = measurements.keys();
        while (metricNames.hasNext()) {
            Object value = measurements.opt(metricNames.next());
            if (!isFiniteNumber(value) || ((Number) value).doubleValue() < 0d) return false;
        }
        return true;
    }

    private static boolean isFiniteNumber(Object value) {
        if (!(value instanceof Number)) return false;
        double number = ((Number) value).doubleValue();
        return !Double.isNaN(number) && !Double.isInfinite(number);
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
            return isValidProfile(profile) ? profile : null;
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
