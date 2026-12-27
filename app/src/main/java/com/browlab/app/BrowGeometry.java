package com.browlab.app;

/**
 * Small, deterministic geometry helpers for checking anatomical guide candidates.
 * This class deliberately uses primitive arrays so the algorithms can be unit-tested
 * on the JVM without Android graphics classes.
 */
public final class BrowGeometry {
    private BrowGeometry() { }

    /**
     * Finds the brow landmark closest to the guide ray from a nasal reference through
     * an eye corner. maxExtension is measured in multiples of the reference segment.
     * Returns -1 when no candidate is close enough or lies on the forward ray.
     */
    public static int nearestIndexOnExtendedGuide(
            float[] xs, float[] ys,
            float originX, float originY,
            float throughX, float throughY,
            float maxExtension, float maxDistance) {
        validateCoordinates(xs, ys);
        if (!isFinite(originX) || !isFinite(originY)
                || !isFinite(throughX) || !isFinite(throughY)
                || !isFinite(maxExtension) || !isFinite(maxDistance)
                || maxExtension <= 0f || maxDistance < 0f) {
            return -1;
        }

        float dx = throughX - originX;
        float dy = throughY - originY;
        float lengthSquared = dx * dx + dy * dy;
        if (lengthSquared < 1.0e-6f) return -1;
        float length = (float) Math.sqrt(lengthSquared);
        int bestIndex = -1;
        float bestDistance = Float.MAX_VALUE;

        for (int i = 0; i < xs.length; i++) {
            if (!isFinite(xs[i]) || !isFinite(ys[i])) continue;
            float px = xs[i] - originX;
            float py = ys[i] - originY;
            float projection = (px * dx + py * dy) / lengthSquared;
            if (projection < 0f || projection > maxExtension) continue;
            float perpendicularDistance = Math.abs(dx * py - dy * px) / length;
            if (perpendicularDistance < bestDistance) {
                bestDistance = perpendicularDistance;
                bestIndex = i;
            }
        }
        return bestDistance <= maxDistance ? bestIndex : -1;
    }

    /** Returns the index with the smallest y value in [fromInclusive, toExclusive). */
    public static int highestInteriorIndex(float[] ys, int fromInclusive, int toExclusive) {
        if (ys == null || fromInclusive < 0 || toExclusive > ys.length
                || fromInclusive >= toExclusive) return -1;
        int bestIndex = -1;
        float bestY = Float.MAX_VALUE;
        for (int i = fromInclusive; i < toExclusive; i++) {
            if (isFinite(ys[i]) && ys[i] < bestY) {
                bestY = ys[i];
                bestIndex = i;
            }
        }
        return bestIndex;
    }

    /**
     * Rejects a brow landmark group that is implausibly far from its own eye.
     * This is an overlay safety gate, not a brow segmentation or anatomy classifier.
     */
    public static boolean isBrowWithinEyeEnvelope(
            float[] xs, float[] ys,
            float eyeStartX, float eyeEndX, float eyeCenterY,
            float horizontalMarginInEyeWidths,
            float maxAboveInEyeWidths, float maxBelowInEyeWidths) {
        if (xs == null || ys == null || xs.length != ys.length || xs.length < 3
                || !isFinite(eyeStartX) || !isFinite(eyeEndX) || !isFinite(eyeCenterY)
                || !isFinite(horizontalMarginInEyeWidths)
                || !isFinite(maxAboveInEyeWidths) || !isFinite(maxBelowInEyeWidths)) {
            return false;
        }
        float eyeWidth = Math.abs(eyeEndX - eyeStartX);
        if (eyeWidth < 1f || horizontalMarginInEyeWidths < 0f
                || maxAboveInEyeWidths <= 0f || maxBelowInEyeWidths < 0f) return false;

        float minX = Math.min(eyeStartX, eyeEndX) - eyeWidth * horizontalMarginInEyeWidths;
        float maxX = Math.max(eyeStartX, eyeEndX) + eyeWidth * horizontalMarginInEyeWidths;
        float minY = eyeCenterY - eyeWidth * maxAboveInEyeWidths;
        float maxY = eyeCenterY + eyeWidth * maxBelowInEyeWidths;
        int inside = 0;
        for (int i = 0; i < xs.length; i++) {
            if (isFinite(xs[i]) && isFinite(ys[i])
                    && xs[i] >= minX && xs[i] <= maxX
                    && ys[i] >= minY && ys[i] <= maxY) {
                inside++;
            }
        }
        return inside >= Math.max(3, (int) Math.ceil(xs.length * 0.75d));
    }

    private static void validateCoordinates(float[] xs, float[] ys) {
        if (xs == null || ys == null || xs.length != ys.length || xs.length == 0) {
            throw new IllegalArgumentException("Coordinate arrays must be non-empty and have equal length.");
        }
    }

    private static boolean isFinite(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value);
    }
}