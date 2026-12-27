package com.browlab.app;

/**
 * Locates approximate eyebrow reference zones using Face Landmarker brow
 * landmarks. These rectangular regions include surrounding skin and are not
 * segmentation masks, hair boundaries, or guarantees that individual hairs
 * are visible.
 */
public final class EyebrowRegionAssessor {
    public static final int[] BROW_A = {70, 63, 105, 66, 107, 55, 65, 52, 53, 46};
    public static final int[] BROW_B = {300, 293, 334, 296, 336, 285, 295, 282, 283, 276};

    private EyebrowRegionAssessor() { }

    public static final class Region {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        private Region(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public int width() { return right - left; }
        public int height() { return bottom - top; }
        public boolean isUsable() { return width() >= 8 && height() >= 6; }
    }

    public static Region compute(float[][] landmarks, int[] chain,
                                 int imageWidth, int imageHeight) {
        if (landmarks == null || chain == null || chain.length < 3
                || imageWidth <= 0 || imageHeight <= 0) return null;

        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        for (int index : chain) {
            if (index < 0 || index >= landmarks.length || landmarks[index] == null
                    || landmarks[index].length < 2) return null;
            float x = landmarks[index][0];
            float y = landmarks[index][1];
            if (!Float.isFinite(x) || !Float.isFinite(y)
                    || x < 0f || x > 1f || y < 0f || y > 1f) return null;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }

        float spanX = maxX - minX;
        float spanY = maxY - minY;
        if (spanX < 0.008f || spanY < 0.003f) return null;

        float padX = Math.max(spanX * 0.12f, 0.006f);
        float padY = Math.max(spanY * 0.50f, 0.012f);
        int left = clamp((int) Math.floor((minX - padX) * imageWidth), 0, imageWidth);
        int top = clamp((int) Math.floor((minY - padY) * imageHeight), 0, imageHeight);
        int right = clamp((int) Math.ceil((maxX + padX) * imageWidth), 0, imageWidth);
        int bottom = clamp((int) Math.ceil((maxY + padY) * imageHeight), 0, imageHeight);
        Region region = new Region(left, top, right, bottom);
        return region.isUsable() ? region : null;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
