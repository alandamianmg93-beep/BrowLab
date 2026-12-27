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
        private final float facialBilateralDeviationIndex;
        private final float browAnchorDeviationIndex;
        private final boolean valid;

        private Result(Map<String, Float> ratios, float facialBilateralDeviationIndex,
                       float browAnchorDeviationIndex, boolean valid) {
            this.ratios = Collections.unmodifiableMap(new LinkedHashMap<>(ratios));
            this.facialBilateralDeviationIndex = facialBilateralDeviationIndex;
            this.browAnchorDeviationIndex = browAnchorDeviationIndex;
            this.valid = valid;
        }

        public Map<String, Float> getRatios() { return ratios; }
        /** 2D bilateral deviation from the midline using facial landmarks, excluding brows. */
        public float getFacialBilateralDeviationIndex() { return facialBilateralDeviationIndex; }
        /** Deviation of the two brow anchor landmarks only; not full eyebrow-shape asymmetry. */
        public float getBrowAnchorDeviationIndex() { return browAnchorDeviationIndex; }
        public boolean isValid() { return valid; }
    }

    /** Account for non-square frames and remove image-plane roll using the outer eyes. */
    public static Result analyze(float[][] normalized, int width, int height) {
        if (width <= 0 || height <= 0 || normalized == null || normalized.length < MIN_LANDMARKS
                || !validPoint(normalized, EYE_OUTER_LEFT) || !validPoint(normalized, EYE_OUTER_RIGHT)) {
            return invalid(Collections.emptyMap());
        }
        float[] a = normalized[EYE_OUTER_LEFT], b = normalized[EYE_OUTER_RIGHT];
        double dx = (b[0] - a[0]) * width, dy = (b[1] - a[1]) * height;
        double eyeSpan = Math.hypot(dx, dy);
        if (eyeSpan < 1) return invalid(Collections.emptyMap());
        // A single isotropic normalization keeps projected x and y comparable.
        double scale = 1.0 / (eyeSpan * 2 * Math.hypot(width, height));
        float[][] leveled = new float[normalized.length][];
        for (int i=0; i<normalized.length; i++) {
            if (!validPoint(normalized, i)) continue;
            double x = (normalized[i][0] - .5) * width;
            double y = (normalized[i][1] - .5) * height;
            leveled[i] = new float[]{(float)(.5+(dx*x+dy*y)*scale), (float)(.5+(dx*y-dy*x)*scale)};
        }
        return analyze(leveled);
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
        int[][] facialPairs = {
                {EYE_OUTER_LEFT, EYE_OUTER_RIGHT},
                {EYE_INNER_LEFT, EYE_INNER_RIGHT},
                {FACE_LEFT, FACE_RIGHT},
                {NOSE_LEFT, NOSE_RIGHT},
                {MOUTH_LEFT, MOUTH_RIGHT}
        };
        float facialDeviationSum = 0f;
        for (int[] pair : facialPairs) {
            float deviation = bilateralDeviation(
                    points, pair[0], pair[1], midlineX, faceWidth);
            if (!Float.isFinite(deviation)) return invalid(values);
            facialDeviationSum += deviation;
        }
        float facialDeviationIndex = facialDeviationSum / facialPairs.length;
        float browAnchorDeviationIndex = bilateralDeviation(
                points, BROW_LEFT, BROW_RIGHT, midlineX, faceWidth);
        if (!Float.isFinite(facialDeviationIndex) || !Float.isFinite(browAnchorDeviationIndex)) {
            return invalid(values);
        }
        return new Result(values, facialDeviationIndex, browAnchorDeviationIndex, true);
    }

    private static Result invalid(Map<String, Float> values) {
        return new Result(values, Float.NaN, Float.NaN, false);
    }

    private static boolean validPoint(float[][] points, int index) {
        if (index < 0 || index >= points.length || points[index] == null
                || points[index].length < 2) return false;
        float x = points[index][0], y = points[index][1];
        return Float.isFinite(x) && Float.isFinite(y)
                && x >= 0f && x <= 1f && y >= 0f && y <= 1f;
    }

    private static float bilateralDeviation(float[][] p, int left, int right,
                                             float midlineX, float faceWidth) {
        float horizontalDifference = Math.abs(Math.abs(p[left][0] - midlineX)
                - Math.abs(p[right][0] - midlineX));
        float verticalDifference = Math.abs(p[left][1] - p[right][1]);
        return (float) Math.sqrt(horizontalDifference * horizontalDifference
                + verticalDifference * verticalDifference) / faceWidth;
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
