package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class EyebrowRegionAssessorTest {
    @Test public void computesExpandedRegionInsideImageBounds() {
        float[][] points = new float[478][3];
        int[] chain = {10, 11, 12, 13};
        points[10] = new float[]{0.40f, 0.30f, 0f};
        points[11] = new float[]{0.50f, 0.28f, 0f};
        points[12] = new float[]{0.60f, 0.29f, 0f};
        points[13] = new float[]{0.45f, 0.32f, 0f};
        EyebrowRegionAssessor.Region region =
                EyebrowRegionAssessor.compute(points, chain, 1200, 1600);
        assertNotNull(region);
        assertTrue(region.isUsable());
        assertTrue(region.left >= 0 && region.top >= 0);
        assertTrue(region.right <= 1200 && region.bottom <= 1600);
        assertTrue(region.left < 480);
        assertTrue(region.right > 720);
        assertTrue(region.top < 448);
        assertTrue(region.bottom > 512);
    }

    @Test public void rejectsMissingOrInvalidLandmarkInsteadOfGuessingRegion() {
        float[][] points = new float[478][3];
        int[] chain = {70, 63, 105};
        points[70] = new float[]{0.4f, 0.3f, 0f};
        points[63] = new float[]{0.5f, 0.3f, 0f};
        points[105] = null;
        assertNull(EyebrowRegionAssessor.compute(points, chain, 1000, 1000));
        points[105] = new float[]{Float.NaN, 0.3f, 0f};
        assertNull(EyebrowRegionAssessor.compute(points, chain, 1000, 1000));
    }

    @Test public void rejectsDegenerateLandmarkChain() {
        float[][] points = new float[478][3];
        int[] chain = {70, 63, 105};
        points[70] = new float[]{0.4f, 0.3f, 0f};
        points[63] = new float[]{0.4f, 0.3f, 0f};
        points[105] = new float[]{0.4f, 0.3f, 0f};
        assertNull(EyebrowRegionAssessor.compute(points, chain, 1000, 1000));
    }
}
