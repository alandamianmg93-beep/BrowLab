package com.browlab.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class LandmarkStabilityTest {
    private static final int[] REFERENCES = {0, 1, 2};

    @Test
    public void acceptsStableReferenceLandmarksAcrossFiveFrames() {
        List<float[]> frames = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            float jitter = (i - 2.5f) * 0.001f;
            frames.add(new float[]{
                    0.20f + jitter, 0.30f, 0f,
                    0.40f, 0.50f + jitter, 0f,
                    0.60f + jitter, 0.70f - jitter, 0f
            });
        }
        assertTrue(LandmarkStability.isStable(frames, REFERENCES, 0.01f));
    }

    @Test
    public void rejectsHeadMovementEvenWhenFrameCountIsSufficient() {
        List<float[]> frames = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            float movement = i * 0.02f;
            frames.add(new float[]{
                    0.20f + movement, 0.30f, 0f,
                    0.40f, 0.50f + movement, 0f,
                    0.60f, 0.70f, 0f
            });
        }
        assertFalse(LandmarkStability.isStable(frames, REFERENCES, 0.01f));
    }

    @Test
    public void requiresAtLeastFiveFrames() {
        List<float[]> frames = new ArrayList<>();
        for (int i = 0; i < 4; i++) frames.add(new float[]{0.2f,0.3f,0f});
        assertFalse(LandmarkStability.isStable(frames, new int[]{0}, 0.01f));
    }

    @Test
    public void rejectsMissingOrNonFiniteReferenceData() {
        List<float[]> frames = new ArrayList<>();
        for (int i = 0; i < 5; i++) frames.add(new float[]{0.2f,0.3f,0f});
        frames.get(2)[0] = Float.NaN;
        assertFalse(LandmarkStability.isStable(frames, new int[]{0}, 0.01f));
    }
}