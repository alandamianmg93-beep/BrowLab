package com.browlab.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * First-pass 3D-relative eyebrow geometry derived from MediaPipe Face Landmarker.
 *
 * Coordinates remain normalized to the source image and z remains MediaPipe's
 * relative depth. This class does not claim metric reconstruction or mesh-surface
 * anchoring. Its output is suitable as a geometric proposal for later projection
 * and tracking work, not as a depilation-safety mask.
 */
public final class BrowVisagismEngine {
    private static final int MIN_LANDMARKS = 455;
    private static final float MIN_EYE_DISTANCE = 0.015f;

    // Five-point eyebrow chains and eye corners from the MediaPipe Face Mesh topology.
    private static final int[] BROW_A = {70, 63, 105, 66, 107};
    private static final int[] BROW_B = {336, 296, 334, 293, 300};
    private static final int[] EYE_A = {33, 133};
    private static final int[] EYE_B = {362, 263};

    public enum Side { A, B }
    public enum Position { START_UPPER, START_LOWER, ARCH_UPPER, ARCH_LOWER, TAIL_UPPER, TAIL_LOWER }

    public static final class Point3 {
        public final float x, y, z;
        Point3(float x, float y, float z) { this.x=x; this.y=y; this.z=z; }
    }

    public static final class Anchor {
        public final Side side;
        public final Position position;
        public final Point3 point;
        /** Geometric input validity only; not a learned confidence score. */
        public final float confidence;

        Anchor(Side side, Position position, Point3 point, float confidence) {
            this.side=side; this.position=position; this.point=point; this.confidence=confidence;
        }
    }

    public static final class Design {
        public final List<Anchor> anchors;
        public final float eyeDistance;
        public final boolean valid;

        Design(List<Anchor> anchors, float eyeDistance, boolean valid) {
            this.anchors=Collections.unmodifiableList(new ArrayList<>(anchors));
            this.eyeDistance=eyeDistance;
            this.valid=valid;
        }
    }

    private BrowVisagismEngine() { }

    /**
     * @param landmarks normalized [x,y,z] triples in MediaPipe landmark index order.
     * @return 12 anchors (six per side), or an invalid empty design when input is unsafe.
     */
    public static Design build(float[][] landmarks) {
        if (landmarks == null || landmarks.length < MIN_LANDMARKS)
            return new Design(Collections.emptyList(), 0f, false);
        for (float[] p : landmarks) {
            if (p == null || p.length < 3 || !finite(p[0]) || !finite(p[1]) || !finite(p[2]))
                return new Design(Collections.emptyList(), 0f, false);
        }

        Point3 eyeA = midpoint(landmarks[EYE_A[0]], landmarks[EYE_A[1]]);
        Point3 eyeB = midpoint(landmarks[EYE_B[0]], landmarks[EYE_B[1]]);
        float eyeDistance = distance2d(eyeA, eyeB);
        if (!finite(eyeDistance) || eyeDistance < MIN_EYE_DISTANCE)
            return new Design(Collections.emptyList(), eyeDistance, false);

        List<Anchor> out = new ArrayList<>(12);
        addSide(out, landmarks, BROW_A, eyeA, Side.A, eyeDistance);
        addSide(out, landmarks, BROW_B, eyeB, Side.B, eyeDistance);
        return new Design(out, eyeDistance, out.size() == 12);
    }

    private static void addSide(List<Anchor> out, float[][] points, int[] brow,
                                Point3 eyeCenter, Side side, float eyeDistance) {
        int[] selected = {brow[0], brow[2], brow[4]};
        Position[] upper = {Position.START_UPPER, Position.ARCH_UPPER, Position.TAIL_UPPER};
        Position[] lower = {Position.START_LOWER, Position.ARCH_LOWER, Position.TAIL_LOWER};
        float offset = eyeDistance * 0.035f;

        for (int i=0; i<selected.length; i++) {
            float[] source = points[selected[i]];
            Point3 base = new Point3(source[0], source[1], source[2]);
            float dx = base.x - eyeCenter.x;
            float dy = base.y - eyeCenter.y;
            float length = (float)Math.sqrt(dx*dx + dy*dy);
            if (length < 1e-5f) {
                out.clear();
                return;
            }
            float nx = dx / length, ny = dy / length;
            Point3 upperPoint = new Point3(base.x + nx*offset, base.y + ny*offset, base.z);
            Point3 lowerPoint = new Point3(base.x - nx*offset, base.y - ny*offset, base.z);
            out.add(new Anchor(side, upper[i], upperPoint, 0.5f));
            out.add(new Anchor(side, lower[i], lowerPoint, 0.5f));
        }
    }

    private static Point3 midpoint(float[] a, float[] b) {
        return new Point3((a[0]+b[0])*0.5f, (a[1]+b[1])*0.5f, (a[2]+b[2])*0.5f);
    }
    private static float distance2d(Point3 a, Point3 b) {
        float dx=a.x-b.x, dy=a.y-b.y;
        return (float)Math.sqrt(dx*dx+dy*dy);
    }
    private static boolean finite(float v) { return !Float.isNaN(v) && !Float.isInfinite(v); }
}
