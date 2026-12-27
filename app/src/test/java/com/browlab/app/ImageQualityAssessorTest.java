package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class ImageQualityAssessorTest {
    @Test public void rejectsInvalidSampleDimensions() {
        try {
            ImageQualityAssessor.analyze(640, 640, 2, 2, new int[4]);
            fail("Expected invalid tiny sample to be rejected");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    @Test public void uniformDarkImageProducesLightingAndDetailWarnings() {
        int[] pixels = new int[64 * 64];
        java.util.Arrays.fill(pixels, 0xFF101010);
        ImageQualityAssessor.Metrics metrics =
                ImageQualityAssessor.analyze(1280, 1280, 64, 64, pixels);
        assertTrue(metrics.hasWarnings());
        assertTrue(metrics.summary().contains("Iluminación posiblemente baja"));
        assertTrue(metrics.summary().contains("posible desenfoque"));
    }

    @Test public void texturedImageHasMoreHighFrequencyDetailThanUniformImage() {
        int[] flat = new int[64 * 64];
        int[] checker = new int[64 * 64];
        java.util.Arrays.fill(flat, 0xFF808080);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int value = ((x + y) & 1) == 0 ? 70 : 180;
                checker[y * 64 + x] = 0xFF000000 | (value << 16) | (value << 8) | value;
            }
        }
        ImageQualityAssessor.Metrics flatMetrics =
                ImageQualityAssessor.analyze(1280, 1280, 64, 64, flat);
        ImageQualityAssessor.Metrics checkerMetrics =
                ImageQualityAssessor.analyze(1280, 1280, 64, 64, checker);
        assertTrue(checkerMetrics.laplacianVariance > flatMetrics.laplacianVariance);
    }

    @Test public void localPatchDoesNotMisreportItsSmallCropAsSourceResolution() {
        int width = 32;
        int height = 24;
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int value = ((x + y) & 1) == 0 ? 70 : 180;
                pixels[y * width + x] = 0xFF000000 | (value << 16) | (value << 8) | value;
            }
        }
        ImageQualityAssessor.Metrics metrics =
                ImageQualityAssessor.analyzePatch(180, 42, width, height, pixels);
        assertFalse(metrics.summary().contains("Resolución limitada"));
    }

    @Test public void reportsLimitedSourceResolution() {
        int[] pixels = new int[16 * 16];
        java.util.Arrays.fill(pixels, 0xFF808080);
        ImageQualityAssessor.Metrics metrics =
                ImageQualityAssessor.analyze(480, 640, 16, 16, pixels);
        assertTrue(metrics.summary().contains("Resolución limitada"));
    }
}
