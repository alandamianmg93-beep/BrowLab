package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class ViewOrientationAssessorTest {
    @Test public void calculatesNoseOffsetRelativeToCheekMidpoint() {
        float[][] points = new float[478][3];
        points[1] = new float[]{0.56f, 0.5f, 0f};
        points[234] = new float[]{0.2f, 0.5f, 0f};
        points[454] = new float[]{0.8f, 0.5f, 0f};
        assertEquals(0.10f, ViewOrientationAssessor.noseOffset(points), 1e-5f);
    }

    @Test public void recognizesFrontalCandidateWithoutClaimingPoseAngle() {
        assertEquals(ViewOrientationAssessor.Classification.FRONT_CANDIDATE,
                ViewOrientationAssessor.classifyFront(0.10f));
        assertEquals(ViewOrientationAssessor.Classification.TOO_FRONTAL,
                ViewOrientationAssessor.classifyFront(-0.24f));
    }

    @Test public void distinguishesProfileCandidateFromTooFrontalAndExcessiveTurn() {
        assertEquals(ViewOrientationAssessor.Classification.PROFILE_CANDIDATE,
                ViewOrientationAssessor.classifyProfile(0.30f));
        assertEquals(ViewOrientationAssessor.Classification.TOO_FRONTAL,
                ViewOrientationAssessor.classifyProfile(-0.05f));
        assertEquals(ViewOrientationAssessor.Classification.EXCESSIVE_TURN,
                ViewOrientationAssessor.classifyProfile(0.72f));
    }

    @Test public void detectsOpposingProfileDirections() {
        assertTrue(ViewOrientationAssessor.profilesPointInOppositeImageDirections(0.24f, -0.27f));
        assertFalse(ViewOrientationAssessor.profilesPointInOppositeImageDirections(0.24f, 0.27f));
        assertFalse(ViewOrientationAssessor.profilesPointInOppositeImageDirections(Float.NaN, -0.27f));
    }

    @Test public void excessiveTurnsDoNotPassOpposingProfileCue() {
        assertFalse(ViewOrientationAssessor.profilesPointInOppositeImageDirections(0.8f, -0.3f));
        assertFalse(ViewOrientationAssessor.profilesPointInOppositeImageDirections(0.3f, -0.9f));
    }

    @Test public void invalidOrDegenerateCheekGeometryIsIndeterminate() {
        float[][] points = new float[478][3];
        points[1] = new float[]{0.5f, 0.5f, 0f};
        points[234] = new float[]{0.49f, 0.5f, 0f};
        points[454] = new float[]{0.51f, 0.5f, 0f};
        assertTrue(Float.isNaN(ViewOrientationAssessor.noseOffset(points)));
        assertEquals(ViewOrientationAssessor.Classification.INDETERMINATE,
                ViewOrientationAssessor.classifyProfile(Float.NaN));
    }
}
