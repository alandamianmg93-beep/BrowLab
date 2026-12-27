package com.browlab.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BrowGeometryTest {
    @Test
    public void guideSelectsOnlyPointsOnForwardExtendedRay() {
        float[] xs = {10f, 20f, 30f, -4f, 80f};
        float[] ys = {10f, 20f, 30f, 4f, 80f};
        int index = BrowGeometry.nearestIndexOnExtendedGuide(
                xs, ys, 0f, 0f, 10f, 10f, 2.5f, 1.5f);
        assertEquals(2, index);
    }

    @Test
    public void guideRejectsPointsOutsideDistanceTolerance() {
        int index = BrowGeometry.nearestIndexOnExtendedGuide(
                new float[]{20f, 30f, 40f},
                new float[]{10f, 10f, 10f},
                0f, 0f, 0f, 10f, 2.5f, 2f);
        assertEquals(-1, index);
    }

    @Test
    public void archSelectionUsesInteriorAndDoesNotChooseEndpoints() {
        int index = BrowGeometry.highestInteriorIndex(
                new float[]{-100f, 8f, 3f, 5f, -200f}, 1, 4);
        assertEquals(2, index);
    }

    @Test
    public void acceptsBrowLandmarksNearTheirOwnEye() {
        assertTrue(BrowGeometry.isBrowWithinEyeEnvelope(
                new float[]{10f, 20f, 30f, 40f},
                new float[]{20f, 18f, 17f, 20f},
                10f, 40f, 35f, 0.5f, 1.2f, 0.2f));
    }

    @Test
    public void rejectsBrowLandmarksShiftedAwayFromTheirEye() {
        assertFalse(BrowGeometry.isBrowWithinEyeEnvelope(
                new float[]{210f, 220f, 230f, 240f},
                new float[]{20f, 18f, 17f, 20f},
                10f, 40f, 35f, 0.5f, 1.2f, 0.2f));
    }
}