package com.browlab.app;

/** Per-eye 2D coordinates. These ten mesh vertices estimate a region, not hair edges. */
final class BrowReference {
    // Upper chain runs tail to head. The lower chain runs back from head to tail.
    static final int[][] CHAINS = {
        {70, 63, 105, 66, 107, 55, 65, 52, 53, 46},
        {300, 293, 334, 296, 336, 285, 295, 282, 283, 276}
    };
    static final int[] INNER = {133,362}, OUTER = {33,263}, ALA = {98,327};
    static final int HEAD = 4, TAIL = 0;
    final float x, y, dx, dy, length;
    private final float sign;

    BrowReference(float innerX, float innerY, float outerX, float outerY) {
        x = innerX;
        y = innerY;
        dx = outerX - x;
        dy = outerY - y;
        length = (float) Math.hypot(dx, dy);
        sign = Math.signum(dx);
    }

    boolean usable() {
        return Float.isFinite(length) && length >= 1 && Math.abs(dx) >= .65f * length;
    }

    // U points outward from the nose, V downward even in a mirrored preview.
    float u(float deltaX, float deltaY) { return (dx * deltaX + dy * deltaY) / (length * length); }
    float v(float deltaX, float deltaY) { return sign * (dx * deltaY - dy * deltaX) / (length * length); }
    float projectX(float u, float v) { return u * dx - v * sign * dy; }
    float projectY(float u, float v) { return u * dy + v * sign * dx; }

    static int oppositeEdge(int i) { return 9 - i; }

    /** Returns null for unreliable geometry. No inferred points are inserted. */
    Shape inspect(float[] xs, float[] ys) {
        if (!usable() || xs == null || ys == null || xs.length != 10 || ys.length != 10) return null;
        float[] along = new float[10], down = new float[10];
        for (int i = 0; i < 10; i++) {
            along[i] = u(xs[i] - x, ys[i] - y);
            down[i] = v(xs[i] - x, ys[i] - y);
            if (!Float.isFinite(along[i]) || !Float.isFinite(down[i])
                    || along[i] < -.80f || along[i] > 1.95f || down[i] > .10f
                    || down[i] < -1.65f) return null;
        }
        if (!BrowGeometry.isBrowWithinEyeEnvelope(along, down, 0, 1, 0, .55f, 1.65f, .35f)) {
            return null;
        }
        for (int i = 0; i <= HEAD; i++) {
            if (down[i] >= down[oppositeEdge(i)]) return null;
            if (i > 0 && (along[i] >= along[i-1]
                    || along[oppositeEdge(i)] >= along[oppositeEdge(i-1)])) return null;
        }
        // A user's drag must not fold one edge through a non-neighbouring edge.
        for (int i = 0; i < 10; i++) {
            int next = (i + 1) % 10;
            for (int j = i+2; j < 10; j++) {
                int end = (j + 1) % 10;
                if (end == i) continue;
                if (side(along,down,i,next,j) * side(along,down,i,next,end) <= 0
                        && side(along,down,j,end,i) * side(along,down,j,end,next) <= 0
                        && overlaps(along,i,next,j,end) && overlaps(down,i,next,j,end)) return null;
            }
        }
        int peak = BrowGeometry.highestInteriorIndex(down, 1, HEAD);
        if (peak < 0 || down[peak] >= Math.min(down[TAIL], down[HEAD])) peak = -1;
        return new Shape(peak);
    }

    private static boolean overlaps(float[] p, int a, int b, int c, int d) {
        return Math.max(p[a], p[b]) >= Math.min(p[c], p[d])
                && Math.max(p[c], p[d]) >= Math.min(p[a], p[b]);
    }
    private static float side(float[] x, float[] y, int a, int b, int p) {
        return (x[b]-x[a])*(y[p]-y[a]) - (y[b]-y[a])*(x[p]-x[a]);
    }

    static final class Shape {
        final int arch;
        Shape(int arch) { this.arch = arch; }
        boolean anchor(int index) {
            int upper = Math.min(index, oppositeEdge(index));
            return upper == HEAD || upper == TAIL || upper == arch;
        }
    }
}
