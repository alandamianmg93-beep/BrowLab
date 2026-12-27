package com.browlab.app;

/**
 * Heuristic view-orientation checks using the nose position relative to the
 * two projected cheek anchors. This is a 2D image-space cue only; it is not
 * a calibrated yaw angle and should never be treated as proof of head pose.
 */
public final class ViewOrientationAssessor {
    public static final float FRONT_MAX_ABS_OFFSET = 0.18f;
    public static final float PROFILE_MIN_ABS_OFFSET = 0.12f;
    public static final float PROFILE_MAX_ABS_OFFSET = 0.60f;

    private ViewOrientationAssessor() { }

    public enum Classification {
        FRONT_CANDIDATE,
        PROFILE_CANDIDATE,
        TOO_FRONTAL,
        EXCESSIVE_TURN,
        INDETERMINATE
    }

    public static float noseOffset(float[][] landmarks) {
        if (landmarks == null || landmarks.length <= 454
                || !point(landmarks, 1) || !point(landmarks, 234)
                || !point(landmarks, 454)) return Float.NaN;
        float leftX = landmarks[234][0];
        float rightX = landmarks[454][0];
        float span = Math.abs(rightX - leftX);
        if (!Float.isFinite(span) || span < 0.05f) return Float.NaN;
        float midpoint = (leftX + rightX) * 0.5f;
        float offset = (landmarks[1][0] - midpoint) / span;
        return Float.isFinite(offset) ? offset : Float.NaN;
    }

    public static Classification classifyFront(float offset) {
        if (!Float.isFinite(offset)) return Classification.INDETERMINATE;
        return Math.abs(offset) <= FRONT_MAX_ABS_OFFSET
                ? Classification.FRONT_CANDIDATE : Classification.TOO_FRONTAL;
    }

    public static Classification classifyProfile(float offset) {
        if (!Float.isFinite(offset)) return Classification.INDETERMINATE;
        float magnitude = Math.abs(offset);
        if (magnitude < PROFILE_MIN_ABS_OFFSET) return Classification.TOO_FRONTAL;
        if (magnitude > PROFILE_MAX_ABS_OFFSET) return Classification.EXCESSIVE_TURN;
        return Classification.PROFILE_CANDIDATE;
    }

    /** Returns true only when both profile offsets are finite and have opposite signs. */
    public static boolean profilesPointInOppositeImageDirections(float leftOffset,
                                                                  float rightOffset) {
        return Float.isFinite(leftOffset) && Float.isFinite(rightOffset)
                && Math.abs(leftOffset) >= PROFILE_MIN_ABS_OFFSET
                && Math.abs(rightOffset) >= PROFILE_MIN_ABS_OFFSET
                && Math.abs(leftOffset) <= PROFILE_MAX_ABS_OFFSET
                && Math.abs(rightOffset) <= PROFILE_MAX_ABS_OFFSET
                && Math.signum(leftOffset) != Math.signum(rightOffset);
    }

    private static boolean point(float[][] points, int index) {
        return points[index] != null && points[index].length >= 2
                && Float.isFinite(points[index][0]) && Float.isFinite(points[index][1])
                && points[index][0] >= 0f && points[index][0] <= 1f
                && points[index][1] >= 0f && points[index][1] <= 1f;
    }
}
