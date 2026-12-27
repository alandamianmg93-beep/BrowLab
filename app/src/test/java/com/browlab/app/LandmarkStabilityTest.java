package com.browlab.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class LandmarkStabilityTest {
    private static final int[] REFERENCES = {0, 1, 2};

    @Test
    public void acceptsStableReferenceLandmarksAcrossFiveFrames() {
        List<List<float[]>> frames = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            float jitter = (i - 2.5f) * 0.001f;
            frames.add(frame(
                    new float[]{0.20f + jitter, 0.30f, 0f},
                    new float[]{0.40f, 0.50f + jitter, 0f},
                    new float[]{0.60f + jitter, 0.70f - jitter, 0f}));
        }
        assertTrue(LandmarkStability.isStable(frames, REFERENCES, 0.01f));
    }

    @Test
    public void rejectsHeadMovementEvenWhenFrameCountIsSufficient() {
        List<List<float[]>> frames = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            float movement = i * 0.02f;
            frames.add(frame(
                    new float[]{0.20f + movement, 0.30f, 0f},
                    new float[]{0.40f, 0.50f + movement, 0f},
                    new float[]{0.60f, 0.70f, 0f}));
        }
        assertFalse(LandmarkStability.isStable(frames, REFERENCES, 0.01f));
    }

    @Test
    public void requiresAtLeastFiveFrames() {
        List<List<float[]>> frames = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            frames.add(frame(new float[]{0.2f, 0.3f, 0f}));
        }
        assertFalse(LandmarkStability.isStable(frames, new int[]{0}, 0.01f));
    }

    @Test
    public void rejectsMissingOrNonFiniteReferenceData() {
        List<List<float[]>> frames = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            frames.add(frame(new float[]{0.2f, 0.3f, 0f}));
        }
        frames.get(2).get(0)[0] = Float.NaN;
        assertFalse(LandmarkStability.isStable(frames, new int[]{0}, 0.01f));
    }

    private List<float[]> frame(float[]... points) {
        List<float[]> result = new ArrayList<>();
        for (float[] point : points) result.add(Arrays.copyOf(point, point.length));
        return result;
    }
}