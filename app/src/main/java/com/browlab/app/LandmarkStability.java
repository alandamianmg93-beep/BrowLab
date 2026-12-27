package com.browlab.app;

import java.util.List;

/**
 * Temporal stability checks for a short sequence of Face Landmarker frames.
 * Coordinates are normalized to the detector input; this is a motion/jitter
 * gate, not a pose estimator or a calibrated confidence score.
 */
public final class LandmarkStability {
    private LandmarkStability() { }

    public static boolean isStable(
            List<List<float[]>> frames, int[] referenceIndices, float maxPointStdDev) {
        if (frames == null || frames.size() < 5
                || referenceIndices == null || referenceIndices.length == 0
                || !isFinite(maxPointStdDev) || maxPointStdDev <= 0f) {
            return false;
        }

        List<float[]> firstFrame = frames.get(0);
        int pointCount = firstFrame == null ? 0 : firstFrame.size();
        if (pointCount == 0) return false;
        for (int index : referenceIndices) {
            if (index < 0 || index >= pointCount) return false;
        }

        for (List<float[]> frame : frames) {
            if (frame == null || frame.size() != pointCount) return false;
            for (int index : referenceIndices) {
                float[] point = frame.get(index);
                if (point == null || point.length < 2
                        || !isFinite(point[0]) || !isFinite(point[1])) {
                    return false;
                }
            }
        }

        double thresholdSquared = maxPointStdDev * maxPointStdDev;
        for (int index : referenceIndices) {
            double meanX = 0d;
            double meanY = 0d;
            for (List<float[]> frame : frames) {
                meanX += frame.get(index)[0];
                meanY += frame.get(index)[1];
            }
            meanX /= frames.size();
            meanY /= frames.size();

            double varianceX = 0d;
            double varianceY = 0d;
            for (List<float[]> frame : frames) {
                double dx = frame.get(index)[0] - meanX;
                double dy = frame.get(index)[1] - meanY;
                varianceX += dx * dx;
                varianceY += dy * dy;
            }
            varianceX /= frames.size();
            varianceY /= frames.size();

            // RMS standard deviation across x and y for this reference point.
            double pointVariance = (varianceX + varianceY) * 0.5d;
            if (pointVariance > thresholdSquared) return false;
        }
        return true;
    }

    private static boolean isFinite(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value);
    }
}