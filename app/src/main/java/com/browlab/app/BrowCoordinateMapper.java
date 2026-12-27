package com.browlab.app;

/**
 * Converts normalized detector landmarks into PreviewView coordinates using
 * the exact transform captured for the same camera frame.
 *
 * Kept as plain Java math so it can be unit-tested without an Android runtime.
 */
public final class BrowCoordinateMapper {
    private BrowCoordinateMapper() {}

    /**
     * @param normalizedPoints flat [x0,y0,x1,y1,...] detector coordinates in [0..1]
     * @param imageWidth width of the upright image submitted to the detector
     * @param imageHeight height of the upright image submitted to the detector
     * @param matrixValues Android Matrix values in row-major 3x3 order
     * @return flat [x0,y0,x1,y1,...] coordinates in PreviewView space
     */
    public static float[] mapNormalizedPoints(
            float[] normalizedPoints,
            int imageWidth,
            int imageHeight,
            float[] matrixValues) {
        if (normalizedPoints == null || normalizedPoints.length % 2 != 0) {
            throw new IllegalArgumentException("Points must be a non-null x/y array.");
        }
        if (imageWidth <= 0 || imageHeight <= 0) {
            throw new IllegalArgumentException("Image dimensions must be positive.");
        }
        if (matrixValues == null || matrixValues.length != 9) {
            throw new IllegalArgumentException("A 3x3 transformation matrix is required.");
        }

        float[] mapped = new float[normalizedPoints.length];
        for (int i = 0; i < normalizedPoints.length; i += 2) {
            double x = normalizedPoints[i] * imageWidth;
            double y = normalizedPoints[i + 1] * imageHeight;
            double denominator = matrixValues[6] * x
                    + matrixValues[7] * y + matrixValues[8];
            if (Math.abs(denominator) < 1.0e-8) {
                throw new IllegalArgumentException("Transformation maps a point to infinity.");
            }
            mapped[i] = (float) ((matrixValues[0] * x
                    + matrixValues[1] * y + matrixValues[2]) / denominator);
            mapped[i + 1] = (float) ((matrixValues[3] * x
                    + matrixValues[4] * y + matrixValues[5]) / denominator);
        }
        return mapped;
    }
}
