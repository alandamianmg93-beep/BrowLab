package com.browlab.app;

import java.util.ArrayDeque;

/**
 * Deterministic post-processing of per-class confidence masks.
 *
 * The result describes the model output only. It does not establish that a mask
 * corresponds to real eyebrow hairs, nor does it authorize grooming or removal.
 * No bilateral mirroring or symmetry correction is performed.
 */
public final class BrowMaskAnalyzer {
    private BrowMaskAnalyzer() { }

    public static final class Stats {
        public final int width;
        public final int height;
        public final int foregroundPixels;
        public final float coverage;
        public final float meanForegroundConfidence;
        public final float largestComponentFraction;
        public final int connectedComponents;
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;
        public final boolean touchesImageBoundary;

        private Stats(int width, int height, int foregroundPixels, float coverage,
                      float meanForegroundConfidence, float largestComponentFraction,
                      int connectedComponents, int left, int top, int right, int bottom,
                      boolean touchesImageBoundary) {
            this.width = width;
            this.height = height;
            this.foregroundPixels = foregroundPixels;
            this.coverage = coverage;
            this.meanForegroundConfidence = meanForegroundConfidence;
            this.largestComponentFraction = largestComponentFraction;
            this.connectedComponents = connectedComponents;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.touchesImageBoundary = touchesImageBoundary;
        }

        public boolean hasForeground() { return foregroundPixels > 0; }
        public int boundsWidth() { return hasForeground() ? right - left + 1 : 0; }
        public int boundsHeight() { return hasForeground() ? bottom - top + 1 : 0; }
    }

    public static Stats analyze(float[] confidenceMask, int width, int height,
                                float threshold) {
        if (width <= 0 || height <= 0 || (long) width * height > Integer.MAX_VALUE
                || confidenceMask == null || confidenceMask.length != width * height) {
            throw new IllegalArgumentException("Dimensiones o datos de máscara no válidos.");
        }
        if (!Float.isFinite(threshold) || threshold < 0f || threshold > 1f) {
            throw new IllegalArgumentException("El umbral de confianza debe estar entre 0 y 1.");
        }

        int length = confidenceMask.length;
        boolean[] foreground = new boolean[length];
        int pixels = 0;
        double confidenceSum = 0d;
        int left = width, top = height, right = -1, bottom = -1;
        boolean touchesBoundary = false;
        for (int i = 0; i < length; i++) {
            float confidence = confidenceMask[i];
            if (!Float.isFinite(confidence) || confidence < 0f || confidence > 1f) {
                throw new IllegalArgumentException("La máscara contiene una confianza fuera de [0,1].");
            }
            if (confidence < threshold) continue;
            foreground[i] = true;
            pixels++;
            confidenceSum += confidence;
            int x = i % width;
            int y = i / width;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
            if (x == 0 || y == 0 || x == width - 1 || y == height - 1) {
                touchesBoundary = true;
            }
        }

        if (pixels == 0) {
            return new Stats(width, height, 0, 0f, 0f, 0f, 0,
                    0, 0, 0, 0, false);
        }

        int[] queue = new int[pixels];
        boolean[] visited = new boolean[length];
        int components = 0;
        int largest = 0;
        ArrayDeque<Integer> seeds = new ArrayDeque<>();
        for (int i = 0; i < length; i++) {
            if (!foreground[i] || visited[i]) continue;
            components++;
            int componentSize = 0;
            seeds.add(i);
            visited[i] = true;
            while (!seeds.isEmpty()) {
                int current = seeds.removeFirst();
                componentSize++;
                int x = current % width;
                int y = current / width;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dy == 0) continue;
                        int nx = x + dx;
                        int ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue;
                        int next = ny * width + nx;
                        if (foreground[next] && !visited[next]) {
                            visited[next] = true;
                            seeds.addLast(next);
                        }
                    }
                }
            }
            largest = Math.max(largest, componentSize);
        }

        return new Stats(width, height, pixels, pixels / (float) length,
                (float) (confidenceSum / pixels), largest / (float) pixels,
                components, left, top, right, bottom, touchesBoundary);
    }
}
