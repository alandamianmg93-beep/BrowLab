package com.browlab.app;

/**
 * Maps normalized Face Landmarker points from BrowLab's upright bitmap back
 * into the original ImageProxy buffer, then into PreviewView coordinates.
 *
 * The image is manually rotated before MediaPipe sees it. CameraX's
 * ImageProxyTransformFactory must use the full, unrotated buffer.
 * CoordinateTransform inverts the source transform. Enabling rotation there
 * would apply the inverse twice and turn a horizontal brow vertical.
 *
 * This class contains only Java math and can be tested without Android.
 */
public final class BrowCoordinateMapper {
    private BrowCoordinateMapper() {}

    /**
     * @param uprightNormalizedPoints flat [x0,y0,x1,y1,...] normalized points
     *        returned for the upright bitmap submitted to MediaPipe
     * @param rawImageWidth original ImageProxy buffer width before rotation
     * @param rawImageHeight original ImageProxy buffer height before rotation
     * @param rotationDegrees ImageProxy rotation applied to create the upright bitmap
     * @param matrixValues CameraX source-to-PreviewView Matrix values (row-major 3x3)
     * @return flat [x0,y0,x1,y1,...] coordinates in PreviewView space
     */
    public static float[] mapUprightNormalizedPointsToPreview(
            float[] uprightNormalizedPoints,
            int rawImageWidth,
            int rawImageHeight,
            int rotationDegrees,
            float[] matrixValues) {
        validatePoints(uprightNormalizedPoints);
        if (rawImageWidth <= 0 || rawImageHeight <= 0) {
            throw new IllegalArgumentException("Raw image dimensions must be positive.");
        }
        validateMatrix(matrixValues);

        int rotation = ((rotationDegrees % 360) + 360) % 360;
        if (rotation % 90 != 0) {
            throw new IllegalArgumentException("Rotation must be a multiple of 90 degrees.");
        }

        int uprightWidth = (rotation == 90 || rotation == 270)
                ? rawImageHeight : rawImageWidth;
        int uprightHeight = (rotation == 90 || rotation == 270)
                ? rawImageWidth : rawImageHeight;

        float[] originalBufferPoints = new float[uprightNormalizedPoints.length];
        for (int i = 0; i < uprightNormalizedPoints.length; i += 2) {
            double uprightX = uprightNormalizedPoints[i] * uprightWidth;
            double uprightY = uprightNormalizedPoints[i + 1] * uprightHeight;
            double rawX;
            double rawY;

            switch (rotation) {
                case 90:
                    // Bitmap Matrix.postRotate(90) maps raw (x,y) to (H-y,x).
                    rawX = uprightY;
                    rawY = rawImageHeight - uprightX;
                    break;
                case 180:
                    rawX = rawImageWidth - uprightX;
                    rawY = rawImageHeight - uprightY;
                    break;
                case 270:
                    rawX = rawImageWidth - uprightY;
                    rawY = uprightX;
                    break;
                default:
                    rawX = uprightX;
                    rawY = uprightY;
                    break;
            }

            originalBufferPoints[i] = (float) rawX;
            originalBufferPoints[i + 1] = (float) rawY;
        }
        return applyMatrix(originalBufferPoints, matrixValues);
    }

    /**
     * Cross-check the four corners of the actual CameraX viewport, independently
     * of face position. They should cover the common FILL_CENTER PreviewView
     * once, including its front mirror. Never repair a failed check by guessing.
     */
    static boolean matchesViewport(float[] matrix, int rotation, boolean front,
            int left, int top, int right, int bottom, int width, int height) {
        if (width <= 0 || height <= 0 || right <= left || bottom <= top
                || rotation < 0 || rotation >= 360 || rotation % 90 != 0) return false;
        validateMatrix(matrix);
        float[] corners = applyMatrix(new float[]{
                left, top, right, top, right, bottom, left, bottom}, matrix);
        // CameraX rounds the shared viewport independently for the two streams.
        float tolerance = Math.max(3f, Math.max(width, height) * 0.015f);
        for (int i = 0; i < 4; i++) {
            int target = (i + rotation / 90) % 4;
            boolean onRight = target == 1 || target == 2;
            int x = onRight != front ? width : 0;
            int y = target >= 2 ? height : 0;
            if (Math.abs(corners[i * 2] - x) > tolerance
                    || Math.abs(corners[i * 2 + 1] - y) > tolerance) return false;
        }
        return true;
    }

    private static float[] applyMatrix(float[] points, float[] matrixValues) {
        float[] mapped = new float[points.length];
        for (int i = 0; i < points.length; i += 2) {
            double x = points[i];
            double y = points[i + 1];
            double denominator = matrixValues[6] * x
                    + matrixValues[7] * y + matrixValues[8];
            if (Math.abs(denominator) < 1.0e-8) {
                throw new IllegalArgumentException("Transformation maps a point to infinity.");
            }
            mapped[i] = (float) ((matrixValues[0] * x
                    + matrixValues[1] * y + matrixValues[2]) / denominator);
            mapped[i + 1] = (float) ((matrixValues[3] * x
                    + matrixValues[4] * y + matrixValues[5]) / denominator);
            if (!Float.isFinite(mapped[i]) || !Float.isFinite(mapped[i + 1])) {
                throw new IllegalArgumentException("Invalid preview coordinates.");
            }
        }
        return mapped;
    }

    private static void validatePoints(float[] points) {
        if (points == null || points.length % 2 != 0) {
            throw new IllegalArgumentException("Points must be a non-null x/y array.");
        }
    }

    private static void validateMatrix(float[] matrixValues) {
        if (matrixValues == null || matrixValues.length != 9) {
            throw new IllegalArgumentException("A 3x3 transformation matrix is required.");
        }
    }
}
