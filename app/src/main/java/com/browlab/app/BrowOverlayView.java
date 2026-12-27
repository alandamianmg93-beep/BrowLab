package com.browlab.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.util.AttributeSet;
import android.view.View;

import java.util.HashMap;
import java.util.Map;

/** Draws a smoothed perimeter from MediaPipe eyebrow landmarks over the mirrored front preview. */
public final class BrowOverlayView extends View {
    // MediaPipe Face Mesh brow perimeter indices. They are facial guide points, not hair segmentation.
    private static final int[] BROW_A = {70, 63, 105, 66, 107, 55, 65, 52, 53, 46};
    private static final int[] BROW_B = {300, 293, 334, 296, 336, 285, 295, 282, 283, 276};

    private final Paint cyanPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint magentaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Map<Integer, PointF> landmarks = new HashMap<>();
    private int imageWidth = 640;
    private int imageHeight = 480;
    private int rotationDegrees = 0;
    private boolean mirrored = true;
    private boolean coordinatesMappedToView = false;
    private boolean showContours = true;
    private boolean showPoints = true;
    private float strokeWidthDp = 2.35f;

    public BrowOverlayView(Context context) { super(context); init(); }
    public BrowOverlayView(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        setWillNotDraw(false);
        cyanPaint.setStyle(Paint.Style.STROKE);
        cyanPaint.setStrokeCap(Paint.Cap.ROUND);
        cyanPaint.setStrokeJoin(Paint.Join.ROUND);
        cyanPaint.setColor(0xFF66F4FF);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);
        glowPaint.setColor(0x6655E8F2);

        magentaPaint.setStyle(Paint.Style.STROKE);
        magentaPaint.setStrokeCap(Paint.Cap.ROUND);
        magentaPaint.setStrokeJoin(Paint.Join.ROUND);
        magentaPaint.setColor(0xFFFF8BE0);

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(0x2855E8F2);

        pointPaint.setStyle(Paint.Style.FILL);
        pointPaint.setColor(0xFFFFFFFF);
        pointBorderPaint.setStyle(Paint.Style.STROKE);
        pointBorderPaint.setStrokeWidth(dp(0.8f));
        pointBorderPaint.setColor(0xFF09131A);
        updateStroke();
    }

    public void setFace(Map<Integer, PointF> points, int width, int height, int rotation, boolean isMirrored) {
        landmarks = new HashMap<>(points);
        imageWidth = width;
        imageHeight = height;
        rotationDegrees = rotation;
        mirrored = isMirrored;
        coordinatesMappedToView = false;
        invalidate();
    }

    /** Receives points already transformed by CameraX into PreviewView pixel coordinates. */
    public void setFaceMappedToPreview(Map<Integer, PointF> points) {
        landmarks = new HashMap<>(points);
        coordinatesMappedToView = true;
        invalidate();
    }

    public void clearFace() {
        landmarks.clear();
        coordinatesMappedToView = false;
        invalidate();
    }

    public void setShowContours(boolean show) { showContours = show; invalidate(); }
    public void setShowPoints(boolean show) { showPoints = show; invalidate(); }
    public void setStrokeWidthDp(float width) { strokeWidthDp = width; updateStroke(); invalidate(); }

    private void updateStroke() {
        cyanPaint.setStrokeWidth(dp(strokeWidthDp));
        magentaPaint.setStrokeWidth(dp(strokeWidthDp));
        glowPaint.setStrokeWidth(dp(strokeWidthDp * 3.2f));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (landmarks.isEmpty() || getWidth() == 0 || getHeight() == 0) return;
        drawBrow(canvas, BROW_A, cyanPaint);
        drawBrow(canvas, BROW_B, magentaPaint);
    }

    private void drawBrow(Canvas canvas, int[] indices, Paint outlinePaint) {
        PointF[] points = new PointF[indices.length];
        for (int i = 0; i < indices.length; i++) {
            PointF source = landmarks.get(indices[i]);
            if (source == null) return;
            points[i] = mapPoint(source);
        }

        Path perimeter = smoothPath(points, true);
        if (showContours) {
            canvas.drawPath(perimeter, fillPaint);
            glowPaint.setColor(outlinePaint == cyanPaint ? 0x6655E8F2 : 0x66FF72D2);
            canvas.drawPath(perimeter, glowPaint);
            canvas.drawPath(perimeter, outlinePaint);
            // Stronger, separate upper/lower guide strokes for precise visual reading.
            PointF[] upper = new PointF[5];
            PointF[] lower = new PointF[5];
            System.arraycopy(points, 0, upper, 0, 5);
            System.arraycopy(points, 5, lower, 0, 5);
            Path upperPath = smoothPath(upper, false);
            Path lowerPath = smoothPath(lower, false);
            canvas.drawPath(upperPath, glowPaint);
            canvas.drawPath(lowerPath, glowPaint);
            canvas.drawPath(upperPath, outlinePaint);
            canvas.drawPath(lowerPath, outlinePaint);
        }
        if (showPoints) {
            float radius = dp(2.0f);
            for (PointF point : points) {
                canvas.drawCircle(point.x, point.y, radius + dp(0.6f), pointBorderPaint);
                canvas.drawCircle(point.x, point.y, radius, pointPaint);
            }
        }
    }

    private PointF mapPoint(PointF point) {
        if (coordinatesMappedToView) return new PointF(point.x, point.y);
        boolean quarterTurn = rotationDegrees == 90 || rotationDegrees == 270;
        float orientedWidth = quarterTurn ? imageHeight : imageWidth;
        float orientedHeight = quarterTurn ? imageWidth : imageHeight;
        if (orientedWidth <= 0 || orientedHeight <= 0) return new PointF();

        float scale = Math.max(getWidth() / orientedWidth, getHeight() / orientedHeight);
        float scaledWidth = orientedWidth * scale;
        float scaledHeight = orientedHeight * scale;
        float offsetX = (getWidth() - scaledWidth) * 0.5f;
        float offsetY = (getHeight() - scaledHeight) * 0.5f;
        float nx = mirrored ? 1f - point.x : point.x;
        return new PointF(offsetX + nx * scaledWidth, offsetY + point.y * scaledHeight);
    }

    private Path smoothPath(PointF[] points, boolean close) {
        Path path = new Path();
        if (points.length == 0) return path;
        path.moveTo(points[0].x, points[0].y);
        if (points.length == 1) return path;
        for (int i = 1; i < points.length; i++) {
            PointF previous = points[i - 1];
            PointF current = points[i];
            float midX = (previous.x + current.x) * 0.5f;
            float midY = (previous.y + current.y) * 0.5f;
            path.quadTo(previous.x, previous.y, midX, midY);
        }
        PointF last = points[points.length - 1];
        path.lineTo(last.x, last.y);
        if (close) path.close();
        return path;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
