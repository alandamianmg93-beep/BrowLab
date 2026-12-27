package com.browlab.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Preliminary image-quality indicators. These are advisory only; they are not
 * a face-pose confidence score, clinical assessment, or automatic acceptance gate.
 *
 * Input pixels must be a uniformly sampled ARGB grid covering the source image.
 */
public final class ImageQualityAssessor {
    private ImageQualityAssessor() { }

    public static final class Metrics {
        public final int sourceWidth;
        public final int sourceHeight;
        public final float meanLuminance;
        public final float luminanceStdDev;
        public final float clippedPixelFraction;
        public final float laplacianVariance;
        public final List<String> warnings;

        private Metrics(int sourceWidth, int sourceHeight, float meanLuminance,
                        float luminanceStdDev, float clippedPixelFraction,
                        float laplacianVariance, List<String> warnings) {
            this.sourceWidth = sourceWidth;
            this.sourceHeight = sourceHeight;
            this.meanLuminance = meanLuminance;
            this.luminanceStdDev = luminanceStdDev;
            this.clippedPixelFraction = clippedPixelFraction;
            this.laplacianVariance = laplacianVariance;
            this.warnings = Collections.unmodifiableList(new ArrayList<>(warnings));
        }

        public boolean hasWarnings() { return !warnings.isEmpty(); }

        public String summary() {
            if (warnings.isEmpty()) {
                return "Sin alertas visuales básicas; esto no confirma pose ni visibilidad de cejas.";
            }
            return String.join(" · ", warnings);
        }
    }

    public static Metrics analyze(int sourceWidth, int sourceHeight,
                                  int sampleWidth, int sampleHeight, int[] argbPixels) {
        return analyzeInternal(sourceWidth, sourceHeight, sampleWidth, sampleHeight,
                argbPixels, true);
    }

    /** Measures a local region without mislabeling its small crop as low source resolution. */
    public static Metrics analyzePatch(int patchWidth, int patchHeight,
                                       int sampleWidth, int sampleHeight, int[] argbPixels) {
        return analyzeInternal(patchWidth, patchHeight, sampleWidth, sampleHeight,
                argbPixels, false);
    }

    private static Metrics analyzeInternal(int sourceWidth, int sourceHeight,
                                           int sampleWidth, int sampleHeight,
                                           int[] argbPixels, boolean checkSourceResolution) {
        if (sourceWidth <= 0 || sourceHeight <= 0 || sampleWidth < 3 || sampleHeight < 3
                || argbPixels == null || argbPixels.length != sampleWidth * sampleHeight) {
            throw new IllegalArgumentException("Invalid image sample dimensions or pixels.");
        }

        float[] luminance = new float[argbPixels.length];
        double sum = 0d;
        int clipped = 0;
        for (int i = 0; i < argbPixels.length; i++) {
            int pixel = argbPixels[i];
            int red = (pixel >>> 16) & 0xFF;
            int green = (pixel >>> 8) & 0xFF;
            int blue = pixel & 0xFF;
            float value = 0.2126f * red + 0.7152f * green + 0.0722f * blue;
            luminance[i] = value;
            sum += value;
            if (value <= 8f || value >= 247f) clipped++;
        }

        float mean = (float) (sum / luminance.length);
        double squared = 0d;
        for (float value : luminance) {
            double difference = value - mean;
            squared += difference * difference;
        }
        float standardDeviation = (float) Math.sqrt(squared / luminance.length);

        double laplacianSum = 0d;
        double laplacianSquared = 0d;
        int laplacianCount = 0;
        for (int y = 1; y < sampleHeight - 1; y++) {
            for (int x = 1; x < sampleWidth - 1; x++) {
                int index = y * sampleWidth + x;
                float laplacian = 4f * luminance[index]
                        - luminance[index - 1] - luminance[index + 1]
                        - luminance[index - sampleWidth] - luminance[index + sampleWidth];
                laplacianSum += laplacian;
                laplacianSquared += laplacian * laplacian;
                laplacianCount++;
            }
        }
        double laplacianMean = laplacianSum / Math.max(1, laplacianCount);
        float laplacianVariance = (float) Math.max(0d,
                laplacianSquared / Math.max(1, laplacianCount)
                        - laplacianMean * laplacianMean);
        float clippedFraction = clipped / (float) luminance.length;

        List<String> warnings = new ArrayList<>();
        if (checkSourceResolution && Math.min(sourceWidth, sourceHeight) < 640) {
            warnings.add("Resolución limitada para inspeccionar detalles finos");
        }
        if (mean < 45f) warnings.add("Iluminación posiblemente baja");
        else if (mean > 215f) warnings.add("Iluminación posiblemente excesiva");
        if (standardDeviation < 22f) warnings.add("Contraste visual limitado");
        if (clippedFraction > 0.12f) warnings.add("Zonas oscuras o claras recortadas");
        if (laplacianVariance < 24f) warnings.add("Poco detalle de alta frecuencia; posible desenfoque");

        return new Metrics(sourceWidth, sourceHeight, mean, standardDeviation,
                clippedFraction, laplacianVariance, warnings);
    }
}
