package com.browlab.app;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Conservative, image-relative facial measurements from MediaPipe Face Landmarker.
 *
 * These values describe proportions in the accepted frontal image. They are not
 * millimetre measurements, diagnoses, beauty scores, or a substitute for hair
 * segmentation. The caller must keep the source view and image quality attached
 * to every result.
 */
public final class FacialAnatomyAnalyzer {
    private static final int MIN_LANDMARKS = 455;
    private static final int NOSE_BRIDGE = 1;
    private static final int FACE_TOP = 10;
    private static final int FACE_BOTTOM = 152;
    private static final int FACE_LEFT = 234;
    private static final int FACE_RIGHT = 454;
    private static final int EYE_INNER_LEFT = 133;
    private static final int EYE_OUTER_LEFT = 33;
    private static final int EYE_INNER_RIGHT = 362;
    private static final int EYE_OUTER_RIGHT = 263;
    private static final int BROW_LEFT = 105;
    private static final int BROW_RIGHT = 334;
    private static final int NOSE_LEFT = 98;
    private static final int NOSE_RIGHT = 327;
    private static final int MOUTH_LEFT = 61;
    private static final int MOUTH_RIGHT = 291;

    private FacialAnatomyAnalyzer() { }

    public static final class Result {
        private final Map<String, Float> ratios;
        private final float asymmetryIndex;
        private final boolean valid;

        private Result(Map<String, Float> ratios, float asymmetryIndex, boolean valid) {
            this.ratios = Collections.unmodifiableMap(new LinkedHashMap<>(ratios));
            this.asymmetryIndex = asymmetryIndex;
            this.valid = valid;
        }

        public Map<String, Float> getRatios() { return ratios; }
        public float getAsymmetryIndex() { return asymmetryIndex; }
        public boolean isValid() { return valid; }
    }

    /**
     * @param points normalized [x,y,z] Face Landmarker coordinates in image space.
     * @return relative ratios only; invalid geometry produces valid=false.
     */
    public static Result analyze(float[][] points) {
        Map<String, Float> values = new LinkedHashMap<>();
        if (points == null || points.length < MIN_LANDMARKS) {
            return invalid(values);
        }
        int[] required = {NOSE_BRIDGE, FACE_TOP, FACE_BOTTOM, FACE_LEFT, FACE_RIGHT,
                EYE_INNER_LEFT, EYE_OUTER_LEFT, EYE_INNER_RIGHT, EYE_OUTER_RIGHT,
                BROW_LEFT, BROW_RIGHT, NOSE_LEFT, NOSE_RIGHT, MOUTH_LEFT, MOUTH_RIGHT};
        for (int index : required) {
            if (!validPoint(points, index)) return invalid(values);
        }

        float faceWidth = distance(points[FACE_LEFT], points[FACE_RIGHT]);
        float faceHeight = distance(points[FACE_TOP], points[FACE_BOTTOM]);
        float eyeDistance = distance(points[EYE_INNER_LEFT], points[EYE_INNER_RIGHT]);
        float leftEyeWidth = distance(points[EYE_OUTER_LEFT], points[EYE_INNER_LEFT]);
        float rightEyeWidth = distance(points[EYE_INNER_RIGHT], points[EYE_OUTER_RIGHT]);
        if (!positive(faceWidth) || !positive(faceHeight) || !positive(eyeDistance)
                || !positive(leftEyeWidth) || !positive(rightEyeWidth)) return invalid(values);

        float meanEyeWidth = (leftEyeWidth + rightEyeWidth) * 0.5f;
        put(values, "face_width_to_eye_distance", faceWidth / eyeDistance);
        put(values, "face_height_to_eye_distance", faceHeight / eyeDistance);
        put(values, "interocular_to_mean_eye_width", eyeDistance / meanEyeWidth);
        put(values, "left_to_right_eye_width", leftEyeWidth / rightEyeWidth);
        put(values, "nose_width_to_eye_distance",
                distance(points[NOSE_LEFT], points[NOSE_RIGHT]) / eyeDistance);
        put(values, "mouth_width_to_eye_distance",
                distance(points[MOUTH_LEFT], points[MOUTH_RIGHT]) / eyeDistance);

        float eyeLineY = (points[EYE_INNER_LEFT][1] + points[EYE_OUTER_LEFT][1]
                + points[EYE_INNER_RIGHT][1] + points[EYE_OUTER_RIGHT][1]) * 0.25f;
        float leftBrowGap = Math.abs(points[BROW_LEFT][1] - eyeLineY);
        float rightBrowGap = Math.abs(points[BROW_RIGHT][1] - eyeLineY);
        put(values, "left_brow_eye_gap_to_eye_distance", leftBrowGap / eyeDistance);
        put(values, "right_brow_eye_gap_to_eye_distance", rightBrowGap / eyeDistance);

        float midlineX = points[NOSE_BRIDGE][0];
        float[] asymmetry = new float[] {
                pairAsymmetry(points, EYE_OUTER_LEFT, EYE_OUTER_RIGHT, midlineX, faceWidth),
                pairAsymmetry(points, EYE_INNER_LEFT, EYE_INNER_RIGHT, midlineX, faceWidth),
                pairAsymmetry(points, BROW_LEFT, BROW_RIGHT, midlineX, faceWidth),
                pairAsymmetry(points, FACE_LEFT, FACE_RIGHT, midlineX, faceWidth),
                pairAsymmetry(points, NOSE_LEFT, NOSE_RIGHT, midlineX, faceWidth),
                pairAsymmetry(points, MOUTH_LEFT, MOUTH_RIGHT, midlineX, faceWidth)
        };
        float sum = 0f;
        for (float item : asymmetry) {
            if (!Float.isFinite(item)) return invalid(values);
            sum += item;
        }
        float asymmetryIndex = sum / asymmetry.length;
        if (!Float.isFinite(asymmetryIndex)) return invalid(values);
        return new Result(values, asymmetryIndex, true);
    }

    private static Result invalid(Map<String, Float> values) {
        return new Result(values, Float.NaN, false);
    }

    private static boolean validPoint(float[][] points, int index) {
        if (index < 0 || index >= points.length || points[index] == null
                || points[index].length < 2) return false;
        float x = points[index][0], y = points[index][1];
        return Float.isFinite(x) && Float.isFinite(y)
                && x >= 0f && x <= 1f && y >= 0f && y <= 1f;
    }

    private static float pairAsymmetry(float[][] p, int left, int right,
                                       float midlineX, float faceWidth) {
        return Math.abs(Math.abs(p[left][0] - midlineX)
                - Math.abs(p[right][0] - midlineX)) / faceWidth;
    }

    private static float distance(float[] a, float[] b) {
        float dx = a[0] - b[0], dy = a[1] - b[1];
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static boolean positive(float value) {
        return Float.isFinite(value) && value > 1e-5f;
    }

    private static void put(Map<String, Float> values, String key, float value) {
        if (Float.isFinite(value)) values.put(key, value);
    }
}
