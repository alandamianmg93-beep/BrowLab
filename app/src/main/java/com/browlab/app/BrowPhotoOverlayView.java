package com.browlab.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.view.View;

import org.json.JSONArray;

/**
 * Renders the detected eyebrow-area landmarks over the exact still image
 * analysed by MediaPipe. These are anatomical references, not hair segmentation
 * or a final depilation recommendation.
 */
public final class BrowPhotoOverlayView extends View {
    private static final int[][] BROW_CHAINS = {
            {70, 63, 105, 66, 107, 55, 65, 52, 53, 46},
            {300, 293, 334, 296, 336, 285, 295, 282, 283, 276}
    };
    private static final int[] ALA = {98, 327};
    private static final int[] INNER_EYE = {133, 362};
    private static final int[] OUTER_EYE = {33, 263};

    private final Bitmap bitmap;
    private final PointF[] landmarks;
    private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint contourPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF destination = new RectF();

    public BrowPhotoOverlayView(Context context, Bitmap image, JSONArray encodedPoints) {
        super(context);
        bitmap = image;
        landmarks = decode(encodedPoints);
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);
        glowPaint.setStrokeWidth(dp(7f));
        glowPaint.setColor(0x6655E8F2);
        contourPaint.setStyle(Paint.Style.STROKE);
        contourPaint.setStrokeCap(Paint.Cap.ROUND);
        contourPaint.setStrokeJoin(Paint.Join.ROUND);
        contourPaint.setStrokeWidth(dp(2.2f));
        contourPaint.setColor(0xFF55E8F2);
        pointPaint.setStyle(Paint.Style.FILL);
        pointPaint.setColor(0xFFFFD166);
        guidePaint.setStyle(Paint.Style.STROKE);
        guidePaint.setStrokeWidth(dp(1.4f));
        guidePaint.setColor(0xCCFFD166);
        guidePaint.setPathEffect(new DashPathEffect(new float[]{dp(5f), dp(4f)}, 0f));
        labelPaint.setTextSize(dp(11f));
        labelPaint.setColor(0xFFFFFFFF);
        labelPaint.setShadowLayer(dp(3f), 0f, dp(1f), 0xCC000000);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setContentDescription("Fotografía analizada con referencias anatómicas de cejas");
    }

    private PointF[] decode(JSONArray encoded) {
        PointF[] decoded = new PointF[encoded == null ? 0 : encoded.length()];
        for (int i = 0; i < decoded.length; i++) {
            JSONArray tuple = encoded.optJSONArray(i);
            if (tuple == null || tuple.length() < 2) continue;
            float x = (float) tuple.optDouble(0, Double.NaN);
            float y = (float) tuple.optDouble(1, Double.NaN);
            if (Float.isFinite(x) && Float.isFinite(y)) decoded[i] = new PointF(x, y);
        }
        return decoded;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap == null || bitmap.isRecycled() || getWidth() <= 0 || getHeight() <= 0) return;

        float scale = Math.min(getWidth() / (float) bitmap.getWidth(),
                getHeight() / (float) bitmap.getHeight());
        float drawWidth = bitmap.getWidth() * scale;
        float drawHeight = bitmap.getHeight() * scale;
        float left = (getWidth() - drawWidth) * 0.5f;
        float top = (getHeight() - drawHeight) * 0.5f;
        destination.set(left, top, left + drawWidth, top + drawHeight);
        canvas.drawBitmap(bitmap, null, destination, imagePaint);

        for (int side = 0; side < BROW_CHAINS.length; side++) {
            drawBrow(canvas, side, left, top, scale);
        }
        labelPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("REFERENCIAS ANATÓMICAS · NO ES SEGMENTACIÓN DE VELLO",
                dp(10), getHeight() - dp(10), labelPaint);
    }

    private void drawBrow(Canvas canvas, int side, float left, float top, float scale) {
        int[] chain = BROW_CHAINS[side];
        PointF[] points = new PointF[chain.length];
        for (int i = 0; i < chain.length; i++) {
            PointF normalized = point(chain[i]);
            if (normalized == null || normalized.x < 0f || normalized.x > 1f
                    || normalized.y < 0f || normalized.y > 1f) return;
            points[i] = new PointF(left + normalized.x * bitmap.getWidth() * scale,
                    top + normalized.y * bitmap.getHeight() * scale);
        }

        PointF innerRaw = point(INNER_EYE[side]);
        PointF outerRaw = point(OUTER_EYE[side]);
        PointF alaRaw = point(ALA[side]);
        if (innerRaw == null || outerRaw == null || alaRaw == null) return;
        PointF inner = map(innerRaw, left, top, scale);
        PointF outer = map(outerRaw, left, top, scale);
        PointF mappedAla = map(alaRaw, left, top, scale);
        float eyeY = (inner.y + outer.y) * 0.5f;
        float eyeSpan = Math.abs(inner.x - outer.x);
        if (eyeSpan < 1e-5f) return;
        float browMinY = Float.MAX_VALUE, browMaxY = -Float.MAX_VALUE;
        for (PointF p : points) {
            browMinY = Math.min(browMinY, p.y);
            browMaxY = Math.max(browMaxY, p.y);
        }
        // A profile or poor detection may not expose this brow reliably.
        if (browMinY < eyeY - eyeSpan * 0.55f || browMaxY > eyeY + eyeSpan * 0.65f) return;

        Path path = new Path();
        path.moveTo(points[0].x, points[0].y);
        for (int i = 1; i < points.length; i++) {
            PointF previous = points[i - 1], current = points[i];
            path.quadTo(previous.x, previous.y,
                    (previous.x + current.x) * 0.5f,
                    (previous.y + current.y) * 0.5f);
        }
        path.lineTo(points[points.length - 1].x, points[points.length - 1].y);
        canvas.drawPath(path, glowPaint);
        canvas.drawPath(path, contourPaint);

        for (int i = 0; i < points.length; i++) {
            float radius = (i == 0 || i == 4 || i == points.length - 1) ? dp(4.2f) : dp(2.5f);
            canvas.drawCircle(points[i].x, points[i].y, radius, pointPaint);
        }

        PointF start = points[0];
        PointF tail = points[points.length - 1];
        canvas.drawLine(mappedAla.x, mappedAla.y, start.x, start.y, guidePaint);
        canvas.drawLine(mappedAla.x, mappedAla.y, tail.x, tail.y, guidePaint);
    }

    private PointF point(int index) {
        if (index < 0 || index >= landmarks.length) return null;
        return landmarks[index];
    }

    private PointF map(PointF normalized, float left, float top, float scale) {
        return new PointF(left + normalized.x * bitmap.getWidth() * scale,
                top + normalized.y * bitmap.getHeight() * scale);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
