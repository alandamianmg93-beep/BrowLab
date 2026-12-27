package com.browlab.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BrowCoordinateMapperTest {
    private static final float EPSILON = 0.001f;

    @Test
    public void identityMapsNormalizedPointsToImagePixels() {
        float[] actual = BrowCoordinateMapper.mapNormalizedPoints(
                new float[]{0.25f, 0.5f, 1f, 1f},
                640, 480,
                new float[]{1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f});

        assertEquals(160f, actual[0], EPSILON);
        assertEquals(240f, actual[1], EPSILON);
        assertEquals(640f, actual[2], EPSILON);
        assertEquals(480f, actual[3], EPSILON);
    }

    @Test
    public void appliesScaleAndCenterCropTranslation() {
        float[] actual = BrowCoordinateMapper.mapNormalizedPoints(
                new float[]{0.25f, 0.5f},
                640, 480,
                new float[]{2f, 0f, -100f, 0f, 2f, -50f, 0f, 0f, 1f});

        assertEquals(220f, actual[0], EPSILON);
        assertEquals(430f, actual[1], EPSILON);
    }

    @Test
    public void appliesPreviewMirrorFromCameraTransform() {
        float[] actual = BrowCoordinateMapper.mapNormalizedPoints(
                new float[]{0.25f, 0.5f},
                640, 480,
                new float[]{-1f, 0f, 640f, 0f, 1f, 0f, 0f, 0f, 1f});

        assertEquals(480f, actual[0], EPSILON);
        assertEquals(240f, actual[1], EPSILON);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsOddCoordinateArray() {
        BrowCoordinateMapper.mapNormalizedPoints(
                new float[]{0.5f}, 640, 480,
                new float[]{1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f});
    }
}
