package com.browlab.app;

/** Validation for MediaPipe's flat, column-major 4x4 facial pose transform. */
public final class FacialPoseMatrix {
    public static final int ELEMENT_COUNT = 16;

    private FacialPoseMatrix() { }

    public static boolean isValid(float[] matrix) {
        if (matrix == null || matrix.length != ELEMENT_COUNT) return false;
        for (float value : matrix) {
            if (Float.isNaN(value) || Float.isInfinite(value)) return false;
        }
        return true;
    }

    /** Returns a defensive copy, or null when the matrix is incomplete/invalid. */
    public static float[] copyIfValid(float[] matrix) {
        return isValid(matrix) ? matrix.clone() : null;
    }
}