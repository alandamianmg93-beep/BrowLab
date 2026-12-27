package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class FacialAnatomyAnalyzerTest {
    private float[][] symmetricFace() {
        float[][] p = new float[478][3];
        for (int i = 0; i < p.length; i++) p[i] = new float[] {0.5f, 0.5f, 0f};
        p[1] = new float[] {0.5f, 0.48f, 0f};
        p[10] = new float[] {0.5f, 0.12f, 0f};
        p[152] = new float[] {0.5f, 0.88f, 0f};
        p[234] = new float[] {0.2f, 0.5f, 0f};
        p[454] = new float[] {0.8f, 0.5f, 0f};
        p[133] = new float[] {0.42f, 0.43f, 0f};
        p[33] = new float[] {0.34f, 0.43f, 0f};
        p[362] = new float[] {0.58f, 0.43f, 0f};
        p[263] = new float[] {0.66f, 0.43f, 0f};
        p[105] = new float[] {0.40f, 0.34f, 0f};
        p[334] = new float[] {0.60f, 0.34f, 0f};
        p[98] = new float[] {0.46f, 0.58f, 0f};
        p[327] = new float[] {0.54f, 0.58f, 0f};
        p[61] = new float[] {0.43f, 0.70f, 0f};
        p[291] = new float[] {0.57f, 0.70f, 0f};
        return p;
    }

    @Test public void symmetricLandmarksProduceFiniteRatiosAndLowAsymmetry() {
        FacialAnatomyAnalyzer.Result result = FacialAnatomyAnalyzer.analyze(symmetricFace());
        assertTrue(result.isValid());
        assertTrue(result.getRatios().containsKey("face_width_to_eye_distance"));
        assertEquals(0f, result.getAsymmetryIndex(), 1e-5f);
    }

    @Test public void missingLandmarksAreRejected() {
        assertFalse(FacialAnatomyAnalyzer.analyze(new float[20][3]).isValid());
    }

    @Test public void outOfRangeLandmarkIsRejected() {
        float[][] points = symmetricFace();
        points[1][0] = Float.NaN;
        assertFalse(FacialAnatomyAnalyzer.analyze(points).isValid());
    }

    @Test public void asymmetryIsMeasuredWithoutForcingSymmetry() {
        float[][] points = symmetricFace();
        points[334][0] = 0.63f;
        FacialAnatomyAnalyzer.Result result = FacialAnatomyAnalyzer.analyze(points);
        assertTrue(result.isValid());
        assertTrue(result.getAsymmetryIndex() > 0f);
    }
}
