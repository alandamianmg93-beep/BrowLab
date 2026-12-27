package com.browlab.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** Shared photo and video renderer. Only the live view enables manual adjustments. */
public class BrowOverlayView extends View {
    private final Paint line = stroke(1.5f), halo = stroke(3f), ray = stroke(.9f);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = stroke(1f);
    private final Path path = new Path();
    private final PointF[][] sides = {new PointF[10], new PointF[10]};
    private final BrowReference.Shape[] shapes = new BrowReference.Shape[2];
    private final BrowReference[] axes = new BrowReference[2];
    private Map<Integer, PointF> observed = java.util.Collections.emptyMap();
    // Only local per-eye deltas are stored. Never hold screen-space edits across frames.
    private final Map<Integer, PointF> edits = new HashMap<>();
    private final ArrayDeque<Map<Integer, PointF>> history = new ArrayDeque<>();
    private boolean contours = true, points = true, check, faded, editing, suspended;
    private int active = -1, activeSide;
    private float downX, downY;
    private Map<Integer, PointF> beforeDrag;

    public BrowOverlayView(Context context) {
        super(context);
        ray.setPathEffect(new DashPathEffect(new float[]{dp(4), dp(3)}, 0));
        setPalette(0xFF55E8F2, 0xFFFFFFFF);
    }

    private Paint stroke(float width) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(dp(width));
        return paint;
    }

    public void setFaceMappedToPreview(Map<Integer, PointF> face) {
        observed = face;
        for (int side = 0; side < 2; side++) {
            PointF inner = face.get(BrowReference.INNER[side]);
            PointF outer = face.get(BrowReference.OUTER[side]);
            axes[side] = inner == null || outer == null ? null
                    : new BrowReference(inner.x, inner.y, outer.x, outer.y);
            rebuild(side);
        }
        invalidate();
    }

    private void rebuild(int side) {
        shapes[side] = null;
        BrowReference basis = axes[side];
        if (basis == null || !basis.usable()) return;
        float[] xs = new float[10], ys = new float[10];
        int[] chain = BrowReference.CHAINS[side];
        for (int i = 0; i < chain.length; i++) {
            PointF raw = observed.get(chain[i]);
            if (raw == null) return;
            xs[i] = raw.x;
            ys[i] = raw.y;
        }
        // Check the unedited observation first. Dragging cannot rescue an invalid detection.
        BrowReference.Shape shape = basis.inspect(xs, ys);
        if (shape == null) return;
        boolean changed = false;
        for (int i = 0; i < chain.length; i++) {
            PointF offset = suspended ? null : edits.get(chain[i]);
            if (offset != null) {
                xs[i] += basis.projectX(offset.x, offset.y);
                ys[i] += basis.projectY(offset.x, offset.y);
                changed = true;
            }
            if (xs[i] < 0 || ys[i] < 0 || xs[i] >= getWidth() || ys[i] >= getHeight()) return;
            sides[side][i] = new PointF(xs[i], ys[i]);
        }
        shapes[side] = changed ? basis.inspect(xs, ys) : shape;
    }

    String referenceStatus() {
        if (suspended) return "Ajustes en pausa · revisa en Controles";
        if (!contours && !points) return "Guías y puntos ocultos";
        if (shapes[0] == null && shapes[1] == null) return "Cejas inciertas · vuelve al frente";
        if (shapes[0] == null || shapes[1] == null) return "Solo una ceja evaluable · referencia";
        if (!edits.isEmpty()) return "Ajuste manual · sin validar para depilar";
        return editing ? "Edición activa · arrastra un punto" : "Referencia facial · sin indicación de depilación";
    }

    public void clearFace() {
        finishDrag(false);
        if (!edits.isEmpty() || !history.isEmpty()) suspended = true;
        observed = java.util.Collections.emptyMap();
        shapes[0] = shapes[1] = null;
        invalidate();
    }

    void setFaded(boolean value) {
        if (value) finishDrag(false);
        faded = value;
        setAlpha(value ? .25f : 1f);
    }
    void showAlignmentCheck(boolean value) {
        finishDrag(false);
        check = value;
        invalidate();
    }
    void setEditing(boolean value) { finishDrag(false); editing = value; }
    boolean hasSuspendedEdits() { return suspended; }
    void resumeEdits() {
        suspended = false;
        setFaceMappedToPreview(observed);
    }
    void setShowContours(boolean value) { contours = value; invalidate(); }
    void setShowPoints(boolean value) { finishDrag(false); points = value; invalidate(); }
    void setStrokeWidthDp(float value) {
        line.setStrokeWidth(dp(value));
        halo.setStrokeWidth(dp(value + 1.5f));
        invalidate();
    }
    void setPalette(int color, int pointColor) {
        line.setColor(color);
        dot.setColor(pointColor);
        halo.setColor(color == 0xFF000000 ? 0x88FFFFFF : 0x77000C14);
        rim.setColor(pointColor == 0xFF000000 ? 0xEEFFFFFF : 0xEE041623);
        ray.setColor((color & 0xFFFFFF) | 0xCD000000);
        invalidate();
    }

    void resetAdjustments() {
        finishDrag(false);
        edits.clear();
        history.clear();
        suspended = false;
        setFaceMappedToPreview(observed);
    }
    void undo() {
        finishDrag(false);
        if (history.isEmpty() || suspended) return;
        edits.clear();
        edits.putAll(history.removeLast());
        setFaceMappedToPreview(observed);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (observed.isEmpty()) return;
        if (check) {
            for (int index : new int[]{1,33,133,362,263}) {
                PointF p = observed.get(index);
                if (p == null) continue;
                canvas.drawCircle(p.x, p.y, dp(6), halo);
                canvas.drawCircle(p.x, p.y, dp(6), line);
                canvas.drawCircle(p.x, p.y, dp(1.3f), dot);
            }
            return;
        }
        for (int side = 0; side < 2; side++) {
            BrowReference.Shape shape = shapes[side];
            if (shape == null) continue;
            PointF[] chain = sides[side];
            if (contours) {
                PointF ala = observed.get(BrowReference.ALA[side]);
                if (ala != null && !faded) {
                    guide(canvas, ala, chain[BrowReference.HEAD]);
                    if (shape.arch >= 0) guide(canvas, ala, chain[shape.arch]);
                    guide(canvas, ala, chain[BrowReference.TAIL]);
                }
                path.rewind();
                path.moveTo(chain[0].x, chain[0].y);
                for (int i=1; i<10; i++) path.lineTo(chain[i].x, chain[i].y);
                path.close();
                canvas.drawPath(path, halo);
                canvas.drawPath(path, line);
            }
            if (points && !faded) {
                for (int i=0; i<10; i++) {
                    PointF p = chain[i];
                    float radius = dp(shape.anchor(i) ? 2.8f : 1.5f);
                    canvas.drawCircle(p.x,p.y,radius,dot);
                    canvas.drawCircle(p.x,p.y,radius,rim);
                }
            }
        }
        if (contours && !faded && shapes[0] != null && shapes[1] != null) {
            PointF nose = observed.get(1), bridge = observed.get(168);
            if (nose != null && bridge != null) guide(canvas, nose, bridge);
        }
    }

    private void guide(Canvas canvas, PointF a, PointF b) {
        canvas.drawLine(a.x,a.y,b.x,b.y,ray);
    }

    private void finishDrag(boolean keep) {
        if (active == -1) return;
        if (keep && !edits.equals(beforeDrag)) {
            if (history.size() >= 32) history.removeFirst();
            history.addLast(beforeDrag);
        } else if (!keep) {
            edits.clear();
            edits.putAll(beforeDrag);
            rebuild(activeSide);
        }
        active = -1;
        beforeDrag = null;
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!editing || check || faded || suspended || !points || observed.isEmpty()) return false;
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                float nearest = dp(22f);
                for (int side=0; side<2; side++) {
                    if (shapes[side] == null) continue;
                    for (int i=0; i<10; i++) {
                        PointF p = sides[side][i];
                        float distance = (float) Math.hypot(p.x-x,p.y-y);
                        if (distance < nearest) {
                            activeSide = side;
                            active = BrowReference.CHAINS[side][i];
                            nearest = distance;
                        }
                    }
                }
                if (active < 0) return false;
                beforeDrag = new HashMap<>(edits);
                downX = x;
                downY = y;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (active < 0) return false;
                if (shapes[activeSide] == null) { finishDrag(false); return true; }
                BrowReference axis = axes[activeSide];
                PointF old = edits.get(active);
                float u = axis.u(x-downX,y-downY) + (old == null ? 0 : old.x);
                float v = axis.v(x-downX,y-downY) + (old == null ? 0 : old.y);
                if (Math.hypot(u,v) <= .35) {
                    edits.put(active, new PointF(u,v));
                    rebuild(activeSide);
                    if (shapes[activeSide] == null) {
                        if (old == null) edits.remove(active); else edits.put(active,old);
                        rebuild(activeSide);
                    } else {
                        downX = x;
                        downY = y;
                        invalidate();
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                finishDrag(true);
                performClick();
                return true;
            default:
                finishDrag(false);
                return true;
        }
    }

    @Override public boolean performClick() { super.performClick(); return true; }
    protected final float dp(float value) { return value * getResources().getDisplayMetrics().density; }
}
