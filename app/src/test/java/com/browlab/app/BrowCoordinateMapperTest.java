package com.browlab.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BrowCoordinateMapperTest {
    private static final float EPSILON = 0.001f;
    private static final float[] IDENTITY = {
            1f, 0f, 0f,
            0f, 1f, 0f,
            0f, 0f, 1f
    };

    @Test
    public void mapsZeroDegreeUprightFrame() {
        float[] actual = map(0, 640, 480, 0.25f, 0.5f);
        assertEquals(160f, actual[0], EPSILON);
        assertEquals(240f, actual[1], EPSILON);
    }

    @Test
    public void mapsNinetyDegreeUprightFrameBackToOriginalBuffer() {
        float[] actual = map(90, 640, 480, 0.25f, 0.5f);
        assertEquals(320f, actual[0], EPSILON);
        assertEquals(360f, actual[1], EPSILON);
    }

    @Test
    public void mapsOneHundredEightyDegreeUprightFrameBackToOriginalBuffer() {
        float[] actual = map(180, 640, 480, 0.25f, 0.5f);
        assertEquals(480f, actual[0], EPSILON);
        assertEquals(240f, actual[1], EPSILON);
    }

    @Test
    public void mapsTwoHundredSeventyDegreeUprightFrameBackToOriginalBuffer() {
        float[] actual = map(270, 640, 480, 0.25f, 0.5f);
        assertEquals(320f, actual[0], EPSILON);
        assertEquals(120f, actual[1], EPSILON);
    }

    @Test
    public void appliesCameraXScaleAndCropTranslationAfterInverseRotation() {
        float[] actual = BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                new float[]{0.25f, 0.5f},
                640, 480, 90,
                new float[]{2f, 0f, -100f, 0f, 2f, -50f, 0f, 0f, 1f});

        assertEquals(540f, actual[0], EPSILON);
        assertEquals(670f, actual[1], EPSILON);
    }

    @Test
    public void appliesPreviewMirrorFromCameraTransformWithoutManualMirror() {
        float[] actual = BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                new float[]{0.25f, 0.5f},
                640, 480, 0,
                new float[]{-1f, 0f, 640f, 0f, 1f, 0f, 0f, 0f, 1f});

        assertEquals(480f, actual[0], EPSILON);
        assertEquals(240f, actual[1], EPSILON);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsOddCoordinateArray() {
        BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                new float[]{0.5f}, 640, 480, 0, IDENTITY);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNonRightAngleRotation() {
        BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                new float[]{0.5f, 0.5f}, 640, 480, 45, IDENTITY);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidMatrix() {
        BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                new float[]{0.5f, 0.5f}, 640, 480, 0, new float[]{1f});
    }

    private float[] map(int rotation, int rawWidth, int rawHeight, float x, float y) {
        return BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                new float[]{x, y}, rawWidth, rawHeight, rotation, IDENTITY);
    }
}
