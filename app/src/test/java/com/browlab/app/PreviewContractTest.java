package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class PreviewContractTest {
    // 640x480 buffer, nonzero asymmetric viewport [100,40,500,440].
    // Matrices map unrotated buffer pixels to a 1200x1200 preview.
    private static final float[][] RAW = {
        {3,0,-300, 0,3,-120, 0,0,1},
        {0,-3,1320, 3,0,-300, 0,0,1},
        {-3,0,1500, 0,-3,1320, 0,0,1},
        {0,3,-120, -3,0,1500, 0,0,1}
    };
    @Test public void checksEveryCornerInBothCamerasAndAllRotations() {
        for (int i = 0; i < 4; i++) {
            for (boolean mirror : new boolean[]{false,true}) {
                float[] matrix = RAW[i].clone();
                if (mirror) {
                    matrix[0] *= -1; matrix[1] *= -1; matrix[2] = 1200 - matrix[2];
                }
                assertTrue(BrowCoordinateMapper.matchesViewport(matrix, 90*i, mirror,
                        100,40,500,440,1200,1200));
                assertFalse(BrowCoordinateMapper.matchesViewport(matrix, 90*i, !mirror,
                        100,40,500,440,1200,1200));
                assertFalse(BrowCoordinateMapper.matchesViewport(matrix, 90*i, mirror,
                        0,0,640,480,1200,1200));
                float[] p = BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                        new float[]{.4f,.37f,.6f,.37f}, 640,480,90*i,matrix);
                assertEquals(p[1],p[3],.001f);
                assertEquals(mirror, p[0] > p[2]);
            }
        }
    }

    @Test public void portraitFrontCropOnTallDisplay() {
        // 90 degrees then a horizontal mirror. Rotated viewport width = 288.
        float s = 2480f/640;
        float[] front = {0,s,-96*s, s,0,0, 0,0,1};
        assertTrue(BrowCoordinateMapper.matchesViewport(front,90,true,0,96,640,384,1116,2480));
        float[] pair = BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                new float[]{.35f,.4f,.65f,.4f},640,480,90,front);
        assertArrayEquals(new float[]{837,992,279,992},pair,.001f);
    }

    @Test public void rejectsDuplicateRotationAndStalePreview() {
        assertFalse(BrowCoordinateMapper.matchesViewport(RAW[0],90,false,
                100,40,500,440,1200,1200));
        assertFalse(BrowCoordinateMapper.matchesViewport(RAW[0],0,false,
                100,40,500,440,1200,900));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsNonFiniteTransform() {
        float[] bad = RAW[0].clone();
        bad[0] = Float.NaN;
        BrowCoordinateMapper.matchesViewport(bad,0,false,100,40,500,440,1200,1200);
    }
}
