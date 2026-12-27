package com.browlab.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.DashPathEffect;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.HashMap;
import java.util.Map;

/**
 * Live preliminary facial-reference overlay.
 *
 * Face Landmarker brow-area points are not individual hair or brow-region
 * segmentation. The overlay therefore labels and draws them only as approximate
 * facial landmarks. Anatomical rays are shown only when a nearby, geometrically
 * plausible point can be found; no replacement brow shape is fabricated here.
 */
public final class BrowOverlayView extends View {
    private static final int[] BROW_A = {70, 63, 105, 66, 107, 55, 65, 52, 53, 46};
    private static final int[] BROW_B = {300, 293, 334, 296, 336, 285, 295, 282, 283, 276};
    private static final int[][] PAIRS = {
        {70,300},{63,293},{105,334},{66,296},{107,336},
        {55,285},{65,295},{52,282},{53,283},{46,276}
    };

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint anchorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint visagismPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    // Keep detector observations separate from user-edited design positions.
    private Map<Integer, PointF> observedLandmarks = new HashMap<>();
    private Map<Integer, PointF> landmarks = new HashMap<>();
    private final Map<Integer, PointF> adjustmentOffsets = new HashMap<>();
    private boolean showContours = true, showPoints = true, mirrored = true;
    private boolean pairedAdjustmentEnabled = false;
    private float strokeWidthDp = 2.4f;
    private int lineColor = 0xFF55E8F2, pointColor = 0xFFFFFFFF;
    private int activePoint = -1;
    private float downX, downY;
    private OnPointAdjustedListener adjustmentListener;

    public interface OnPointAdjustedListener { void onPointAdjusted(int index, float x, float y); }

    public BrowOverlayView(Context context) { super(context); init(); }
    public BrowOverlayView(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        setWillNotDraw(false);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);
        pointPaint.setStyle(Paint.Style.FILL);
        pointBorder.setStyle(Paint.Style.STROKE);
        pointBorder.setStrokeWidth(dp(1.2f));
        pointBorder.setColor(0xFF08121B);
        anchorPaint.setStyle(Paint.Style.STROKE);
        anchorPaint.setStrokeWidth(dp(1.5f));
        anchorPaint.setColor(pointColor);
        visagismPaint.setStyle(Paint.Style.STROKE);
        visagismPaint.setStrokeWidth(dp(1.15f));
        visagismPaint.setColor(0xCCFFD166);
        visagismPaint.setPathEffect(new DashPathEffect(new float[]{dp(5), dp(4)}, 0));
        updatePaints();
    }

    public void setFace(Map<Integer, PointF> points, int width, int height, int rotation, boolean isMirrored) {
        setFaceMappedToPreview(points);
        mirrored = isMirrored;
    }

    public void setFaceMappedToPreview(Map<Integer, PointF> points) {
        observedLandmarks = copyPoints(points);
        rebuildEditableLandmarks();
        invalidate();
    }

    /** Paired editing is opt-in; natural asymmetry is preserved by default. */
    public void setPairedAdjustmentEnabled(boolean enabled) {
        pairedAdjustmentEnabled = enabled;
    }

    private void rebuildEditableLandmarks() {
        landmarks = copyPoints(observedLandmarks);
        for (Map.Entry<Integer, PointF> entry : adjustmentOffsets.entrySet()) {
            PointF base = landmarks.get(entry.getKey());
            if (base != null) {
                landmarks.put(entry.getKey(), new PointF(
                        base.x + entry.getValue().x, base.y + entry.getValue().y));
            }
        }
    }

    private Map<Integer, PointF> copyPoints(Map<Integer, PointF> source) {
        Map<Integer, PointF> copy = new HashMap<>();
        for (Map.Entry<Integer, PointF> entry : source.entrySet()) {
            PointF point = entry.getValue();
            if (point != null) copy.put(entry.getKey(), new PointF(point.x, point.y));
        }
        return copy;
    }

    public void clearFace() {
        observedLandmarks.clear();
        landmarks.clear();
        invalidate();
    }
    public void setShowContours(boolean show) { showContours = show; invalidate(); }
    public void setShowPoints(boolean show) { showPoints = show; invalidate(); }
    public void setStrokeWidthDp(float width) { strokeWidthDp = Math.max(1f, Math.min(6f, width)); updatePaints(); invalidate(); }

    public void setPalette(int line, int points) {
        lineColor = line; pointColor = points; updatePaints(); invalidate();
    }

    public void resetAdjustments() {
        adjustmentOffsets.clear();
        rebuildEditableLandmarks();
        invalidate();
    }

    private void updatePaints() {
        linePaint.setColor(lineColor);
        linePaint.setStrokeWidth(dp(strokeWidthDp));
        glowPaint.setColor((lineColor & 0x00FFFFFF) | 0x55000000);
        glowPaint.setStrokeWidth(dp(strokeWidthDp * 3.1f));
        pointPaint.setColor(pointColor);
        anchorPaint.setColor(pointColor);
        visagismPaint.setColor((lineColor & 0x00FFFFFF) | 0xCC000000);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (landmarks.isEmpty()) return;
        drawBrow(canvas, BROW_A, 98, 133, 33);
        drawBrow(canvas, BROW_B, 327, 362, 263);
        if (showContours) drawMidline(canvas);
    }

    private void drawBrow(Canvas canvas, int[] indices, int alaIndex, int innerEyeIndex, int outerEyeIndex) {
        PointF[] points = new PointF[indices.length];
        float[] xs = new float[indices.length];
        float[] ys = new float[indices.length];
        for (int i = 0; i < indices.length; i++) {
            PointF point = landmarks.get(indices[i]);
            if (point == null || !Float.isFinite(point.x) || !Float.isFinite(point.y)) return;
            points[i] = point;
            xs[i] = point.x;
            ys[i] = point.y;
        }

        PointF inner = landmarks.get(innerEyeIndex);
        PointF outer = landmarks.get(outerEyeIndex);
        if (inner == null || outer == null) return;
        float eyeCenterY = (inner.y + outer.y) * 0.5f;

        // Suppress a brow curve when its points are displaced from their own eye.
        // This prevents a broken transform from drawing a convincing-looking curve
        // on a cheek, forehead edge, or unrelated part of the preview.
        if (!BrowGeometry.isBrowWithinEyeEnvelope(
                xs, ys, inner.x, outer.x, eyeCenterY,
                0.55f, 1.65f, 0.35f)) return;

        Path contour = smooth(points);
        if (showContours) {
            canvas.drawPath(contour, glowPaint);
            canvas.drawPath(contour, linePaint);
            drawVisagismLines(canvas, points, xs, ys, alaIndex, innerEyeIndex, outerEyeIndex);
        }
        if (showPoints) {
            for (int i = 0; i < points.length; i++) {
                PointF point = points[i];
                float radius = dp((i == 0 || i == 4 || i == 9) ? 4.4f : 2.8f);
                canvas.drawCircle(point.x, point.y, radius + dp(1.2f), pointBorder);
                canvas.drawCircle(point.x, point.y, radius, pointPaint);
            }
        }
    }

    private void drawVisagismLines(Canvas canvas, PointF[] brow, float[] xs, float[] ys,
                                    int alaIndex, int innerEyeIndex, int outerEyeIndex) {
        PointF ala = landmarks.get(alaIndex);
        PointF inner = landmarks.get(innerEyeIndex);
        PointF outer = landmarks.get(outerEyeIndex);
        if (ala == null || inner == null || outer == null || brow.length < 5) return;

        // The ray extends through each eye corner. Only a nearby brow landmark
        // on the forward ray is accepted; distant points are not silently chosen.
        int startIndex = BrowGeometry.nearestIndexOnExtendedGuide(
                xs, ys, ala.x, ala.y, inner.x, inner.y, 2.6f, dp(28f));
        int tailIndex = BrowGeometry.nearestIndexOnExtendedGuide(
                xs, ys, ala.x, ala.y, outer.x, outer.y, 2.6f, dp(28f));
        int archIndex = BrowGeometry.highestInteriorIndex(ys, 1, ys.length - 1);

        if (startIndex >= 0) {
            PointF start = brow[startIndex];
            canvas.drawLine(ala.x, ala.y, start.x, start.y, visagismPaint);
            if (showPoints) canvas.drawCircle(start.x, start.y, dp(4.5f), anchorPaint);
        }
        if (tailIndex >= 0) {
            PointF tail = brow[tailIndex];
            canvas.drawLine(ala.x, ala.y, tail.x, tail.y, visagismPaint);
            if (showPoints) canvas.drawCircle(tail.x, tail.y, dp(4.5f), anchorPaint);
        }
        if (showPoints && archIndex >= 0) {
            PointF arch = brow[archIndex];
            canvas.drawCircle(arch.x, arch.y, dp(4.5f), anchorPaint);
        }
        // Intentionally no synthetic "recommended brow" curve is drawn from
        // these landmarks. A real proposal requires a validated brow segmentation.
    }

    private void drawMidline(Canvas canvas) {
        PointF nose = landmarks.get(1);
        PointF left = landmarks.get(133), right = landmarks.get(362);
        if (nose == null || left == null || right == null) return;
        // The nose center is the facial midline reference, not the inner-eye midpoint.
        canvas.drawLine(nose.x, Math.min(nose.y, left.y) - dp(18),
                nose.x, Math.max(left.y, right.y) + dp(16), visagismPaint);
    }

    private Path smooth(PointF[] p) {
        Path path=new Path();
        path.moveTo(p[0].x,p[0].y);
        for(int i=1;i<p.length;i++){
            PointF a=p[i-1],b=p[i];
            path.quadTo(a.x,a.y,(a.x+b.x)*0.5f,(a.y+b.y)*0.5f);
        }
        path.lineTo(p[p.length-1].x,p[p.length-1].y);
        return path;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!showPoints || landmarks.isEmpty()) return false;
        switch(event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                activePoint=findNearest(event.getX(),event.getY(),dp(28f));
                downX=event.getX(); downY=event.getY();
                return activePoint!=-1;
            case MotionEvent.ACTION_MOVE:
                if(activePoint!=-1) {
                    PointF old=landmarks.get(activePoint);
                    if(old!=null) {
                        float dx=event.getX()-downX, dy=event.getY()-downY;
                        PointF moved=new PointF(old.x+dx,old.y+dy);
                        landmarks.put(activePoint,moved);
                        PointF previousOffset=adjustmentOffsets.get(activePoint);
                        if(previousOffset==null) previousOffset=new PointF(0f,0f);
                        adjustmentOffsets.put(activePoint,new PointF(previousOffset.x+dx,previousOffset.y+dy));
                        if (pairedAdjustmentEnabled) {
                            int paired = pairedIndex(activePoint);
                            if (paired != -1) {
                                PointF pairedBase = landmarks.get(paired);
                                if (pairedBase != null) {
                                    landmarks.put(paired,
                                            new PointF(pairedBase.x - dx, pairedBase.y + dy));
                                }
                                PointF pairedOffset = adjustmentOffsets.get(paired);
                                if (pairedOffset == null) pairedOffset = new PointF(0f, 0f);
                                adjustmentOffsets.put(paired,
                                        new PointF(pairedOffset.x - dx, pairedOffset.y + dy));
                            }
                        }
                        downX=event.getX(); downY=event.getY();
                        if(adjustmentListener!=null) adjustmentListener.onPointAdjusted(activePoint,moved.x,moved.y);
                        invalidate();
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean handled=activePoint!=-1; activePoint=-1;
                performClick();
                return handled;
            default: return activePoint!=-1;
        }
    }

    @Override public boolean performClick(){ super.performClick(); return true; }

    private int findNearest(float x,float y,float maxDistance) {
        int best=-1; float bestD=maxDistance;
        for(int index: BROW_A) {
            float d=distance(landmarks.get(index),x,y);
            if(d<bestD){bestD=d;best=index;}
        }
        for(int index: BROW_B) {
            float d=distance(landmarks.get(index),x,y);
            if(d<bestD){bestD=d;best=index;}
        }
        return best;
    }
    private float distance(PointF p,float x,float y){return p==null?Float.MAX_VALUE:(float)Math.hypot(p.x-x,p.y-y);}
    private int pairedIndex(int index){for(int[] pair:PAIRS){if(pair[0]==index)return pair[1];if(pair[1]==index)return pair[0];}return -1;}
    private float dp(float v){return v*getResources().getDisplayMetrics().density;}
}
