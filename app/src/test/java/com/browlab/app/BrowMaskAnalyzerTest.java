package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class BrowMaskAnalyzerTest {
    @Test public void computesMaskBoundsConfidenceAndConnectedComponents() {
        int width = 8, height = 6;
        float[] mask = new float[width * height];
        mask[1 * width + 2] = 0.8f;
        mask[1 * width + 3] = 0.9f;
        mask[2 * width + 2] = 0.7f;
        mask[4 * width + 6] = 0.95f;
        BrowMaskAnalyzer.Stats stats = BrowMaskAnalyzer.analyze(mask, width, height, 0.6f);
        assertEquals(4, stats.foregroundPixels);
        assertEquals(2, stats.connectedComponents);
        assertEquals(0.8375f, stats.meanForegroundConfidence, 1e-5f);
        assertEquals(3 / 4f, stats.largestComponentFraction, 1e-5f);
        assertEquals(2, stats.left);
        assertEquals(1, stats.top);
        assertEquals(6, stats.right);
        assertEquals(4, stats.bottom);
        assertFalse(stats.touchesImageBoundary);
    }

    @Test public void reportsEmptyMaskWithoutInventingBoundingBox() {
        BrowMaskAnalyzer.Stats stats =
                BrowMaskAnalyzer.analyze(new float[20], 5, 4, 0.5f);
        assertFalse(stats.hasForeground());
        assertEquals(0, stats.foregroundPixels);
        assertEquals(0, stats.connectedComponents);
        assertEquals(0, stats.boundsWidth());
        assertEquals(0, stats.boundsHeight());
    }

    @Test public void detectsMaskTouchingImageBoundary() {
        float[] mask = new float[16];
        mask[0] = 0.9f;
        BrowMaskAnalyzer.Stats stats = BrowMaskAnalyzer.analyze(mask, 4, 4, 0.5f);
        assertTrue(stats.touchesImageBoundary);
    }

    @Test public void rejectsConfidenceOutsideUnitInterval() {
        float[] mask = new float[9];
        mask[4] = 1.1f;
        try {
            BrowMaskAnalyzer.analyze(mask, 3, 3, 0.5f);
            fail("Out-of-range confidence must be rejected.");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    @Test public void rejectsMismatchedDimensions() {
        try {
            BrowMaskAnalyzer.analyze(new float[8], 3, 3, 0.5f);
            fail("Mismatched mask dimensions must be rejected.");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }
}
