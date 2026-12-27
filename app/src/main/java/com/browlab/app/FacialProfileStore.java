package com.browlab.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * Stores only normalized facial landmarks, numeric measurements and optional
 * Face Landmarker pose transforms. Image/video data and arbitrary metadata are rejected.
 */
public final class FacialProfileStore {
    private static final String PREFS_NAME = "browlab_facial_profile";
    private static final String PROFILE_KEY = "profile_json";
    private static final int LEGACY_SCHEMA_VERSION = 1;
    private static final int SCHEMA_VERSION = 2;

    private FacialProfileStore() { }

    /**
     * Schema 2 profile:
     * {
     *   "views": { "front": [[x,y,z], ...], "turnA": [...], "turnB": [...] },
     *   "measurements": { "faceWidthNormalized": 0.0, ... },
     *   "poseMatrices": { "front": [16 column-major values], ... }
     * }
     *
     * The pose matrices map MediaPipe's canonical face to the observed face.
     * They are pose transforms, not calibrated metric measurements or a fused mesh.
     */
    public static boolean save(Context context, JSONObject derivedProfile) {
        if (context == null || !isValidProfileV2(derivedProfile)) return false;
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

    private static boolean isValidProfileV2(JSONObject profile) {
        if (profile == null || profile.length() != 3
                || !profile.has("views") || !profile.has("measurements")
                || !profile.has("poseMatrices")) return false;

        JSONObject views = profile.optJSONObject("views");
        JSONObject measurements = profile.optJSONObject("measurements");
        JSONObject poseMatrices = profile.optJSONObject("poseMatrices");
        if (views == null || measurements == null || poseMatrices == null
                || views.length() != 3 || measurements.length() == 0
                || poseMatrices.length() != views.length()) return false;

        Iterator<String> viewNames = views.keys();
        while (viewNames.hasNext()) {
            String viewName = viewNames.next();
            JSONArray points = views.optJSONArray(viewName);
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

            JSONArray pose = poseMatrices.optJSONArray(viewName);
            if (pose == null || pose.length() != 16) return false;
            for (int i = 0; i < pose.length(); i++) {
                if (!isFiniteNumber(pose.opt(i))) return false;
            }
        }

        Iterator<String> metricNames = measurements.keys();
        while (metricNames.hasNext()) {
            Object value = measurements.opt(metricNames.next());
            if (!isFiniteNumber(value) || ((Number) value).doubleValue() < 0d) return false;
        }
        return true;
    }

    /** Validates old schema 1 profiles without pose matrices. */
    private static boolean isValidLegacyProfile(JSONObject profile) {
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
            int schemaVersion = envelope.optInt("schemaVersion", -1);
            JSONObject profile = envelope.optJSONObject("profile");
            if (schemaVersion == LEGACY_SCHEMA_VERSION) {
                return isValidLegacyProfile(profile) ? profile : null;
            }
            if (schemaVersion == SCHEMA_VERSION) {
                return isValidProfileV2(profile) ? profile : null;
            }
            return null;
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
