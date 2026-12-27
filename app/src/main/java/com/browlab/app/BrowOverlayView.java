package com.browlab.app;

import android.content.Context;
import android.graphics.Canvas;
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
    private final Paint line = stroke(.85f), halo = stroke(1.65f), ray = stroke(.65f);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = stroke(1f);
    private final Path path = new Path();
    private final PointF[][] sides = {new PointF[10], new PointF[10]};
    private final NaturalBrowContour[] outlines = new NaturalBrowContour[2];
    private final BrowReference.Shape[] shapes = new BrowReference.Shape[2];
    private final BrowReference[] axes = new BrowReference[2];
    private Map<Integer, PointF> observed = java.util.Collections.emptyMap();
    // Only local per-eye deltas are stored. Never hold screen-space edits across frames.
    private final Map<Integer, PointF> edits = new HashMap<>();
    private final ArrayDeque<Map<Integer, PointF>> history = new ArrayDeque<>();
    private boolean contours = true, points = false, check, faded, editing, suspended;
    private int mappingMode;
    private int active = -1, activeSide;
    private float downX, downY;
    private Map<Integer, PointF> beforeDrag;

    public BrowOverlayView(Context context) {
        super(context);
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
        outlines[side] = null;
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
        if (shapes[side] != null) {
            outlines[side] = NaturalBrowContour.fit(basis,xs,ys);
            if (outlines[side] == null) shapes[side] = null;
        }
    }

    String referenceStatus() {
        if (suspended) return "Ajustes en pausa · revisa en Controles";
        if (!contours && !points) return "Guías y puntos ocultos";
        if (shapes[0] == null && shapes[1] == null) return "Cejas inciertas · vuelve al frente";
        if (shapes[0] == null || shapes[1] == null) return "Solo una ceja evaluable · referencia";
        if (!edits.isEmpty()) return "Ajuste manual · sin validar para depilar";
        if (mappingMode>0) {
            VisagismMapping.Landmarks lm=index->{PointF p=observed.get(index);return p==null?null:new float[]{p.x,p.y};};
            if (VisagismMapping.plane(lm,VisagismMapping.side(lm,0),VisagismMapping.side(lm,1))==null)
                return "Contorno visible · visagismo bilateral requiere frente";
        }
        return editing ? "Edición activa · arrastra un punto" : "Contornos suaves · referencia anatómica";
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
    void setMappingMode(int value) { mappingMode=Math.max(0,Math.min(2,value)); invalidate(); }
    void setStrokeWidthDp(float value) {
        line.setStrokeWidth(dp(value));
        halo.setStrokeWidth(dp(value + .8f));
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

    boolean applyReviewedProposal(float[] offsets) {
        if (!BrowDesignHandoff.valid(offsets) || faded || observed.isEmpty()
                || shapes[0] == null || shapes[1] == null) return false;
        finishDrag(false);
        Map<Integer, PointF> old = new HashMap<>(edits);
        boolean wasSuspended = suspended;
        edits.clear();
        suspended = false;
        for (int side=0;side<2;side++) for(int j=0;j<10;j++) {
            float offset=offsets[side*10+j];
            if (offset!=0) edits.put(BrowReference.CHAINS[side][j],new PointF(0,offset));
        }
        setFaceMappedToPreview(observed);
        if (shapes[0]==null || shapes[1]==null) {
            edits.clear(); edits.putAll(old); suspended=wasSuspended;
            setFaceMappedToPreview(observed);
            return false;
        }
        history.clear();
        return true;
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
        if (!faded && mappingMode>0) drawIndependentMapping(canvas);
        for (int side = 0; side < 2; side++) {
            BrowReference.Shape shape = shapes[side];
            if (shape == null) continue;
            PointF[] chain = sides[side];
            if (contours) {
                path.rewind();
                buildOutline(path, axes[side], outlines[side]);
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
    }

    private void drawIndependentMapping(Canvas canvas) {
        VisagismMapping.Landmarks lm=index->{
            PointF p=observed.get(index);
            return p==null?null:new float[]{p.x,p.y};
        };
        VisagismMapping.Side a=VisagismMapping.side(lm,0), b=VisagismMapping.side(lm,1);
        VisagismMapping.Plane frame=VisagismMapping.plane(lm,a,b);
        // Construction comparisons are frontal only. The contour itself remains
        // available in a valid side observation, without projecting false rays.
        if(frame==null) return;
        VisagismMapping.Side[] refs={a,b};
        for(int s=0;s<2;s++){
            VisagismMapping.Side ref=refs[s];
            NaturalBrowContour c=outlines[s];
            if(c==null||shapes[s]==null) continue;
            float high=VisagismMapping.apex(c)[1]-.09f;
            float tailV=c.center[4],tailU=ref.tailAt(tailV);
            // Start: perpendicular above the medial canthus and, if different,
            // a separate perpendicular from the alar border.
            drawGuide(canvas,ref.point(0,0),ref.point(ref.verticalAt(frame,0,0,high),high));
            if(mappingMode==2 && Math.abs(ref.alaU)>.04f)
                drawGuide(canvas,ref.point(ref.alaU,ref.alaV),ref.point(ref.verticalAt(frame,ref.alaU,ref.alaV,high),high));
            // Apex: actual iris lateral limbus, only when gaze/iris is plausible;
            // outer canthus makes the alternate lateral limit explicit.
            if(ref.irisUsable) drawGuide(canvas,ref.point(ref.limbus,ref.limbusV),ref.point(ref.verticalAt(frame,ref.limbus,ref.limbusV,high),high));
            if(mappingMode==2 || !ref.irisUsable)
                drawGuide(canvas,ref.point(1,0),ref.point(ref.verticalAt(frame,1,0,high),high));
            // Tail: line through the alar reference AND outer canthus, extrapolated
            // to the estimated brow height. Never pull the line to the contour.
            if(tailU>.75f && tailU<2.1f)
                drawGuide(canvas,ref.point(ref.alaU,ref.alaV),ref.point(tailU,tailV));
        }
        if(mappingMode==2 && outlines[0]!=null && outlines[1]!=null
                && shapes[0]!=null && shapes[1]!=null) {
            float[] h0=a.point(outlines[0].u[0],outlines[0].center[0]);
            float[] h1=b.point(outlines[1].u[0],outlines[1].center[0]);
            float head=(frame.vertical(h0)+frame.vertical(h1))*.5f;
            float top0=frame.vertical(a.point(outlines[0].u[0],
                    outlines[0].center[0]-outlines[0].radius[0]));
            float top1=frame.vertical(b.point(outlines[1].u[0],
                    outlines[1].center[0]-outlines[1].radius[0]));
            float bot0=frame.vertical(a.point(outlines[0].u[0],
                    outlines[0].center[0]+outlines[0].radius[0]));
            float bot1=frame.vertical(b.point(outlines[1].u[0],
                    outlines[1].center[0]+outlines[1].radius[0]));
            float from=Math.min(frame.horizontal(a.point(outlines[0].u[4],outlines[0].center[4])),
                    frame.horizontal(b.point(outlines[1].u[4],outlines[1].center[4])));
            float to=Math.max(frame.horizontal(a.point(outlines[0].u[4],outlines[0].center[4])),
                    frame.horizontal(b.point(outlines[1].u[4],outlines[1].center[4])));
            drawGuide(canvas,frame.point(from,(top0+top1)*.5f),frame.point(to,(top0+top1)*.5f));
            drawGuide(canvas,frame.point(from,(bot0+bot1)*.5f),frame.point(to,(bot0+bot1)*.5f));
            // Projected bilateral midline, not a screen-vertical line or a line
            // claiming that the nose must be perfectly symmetric.
            float base=Math.max(frame.vertical(a.point(a.alaU,a.alaV)),
                    frame.vertical(b.point(b.alaU,b.alaV)));
            drawGuide(canvas,frame.point(0,head-frame.span*.25f),frame.point(0,base));
        }
    }

    private void drawGuide(Canvas canvas,float[] a,float[] b) {
        if(VisagismMapping.valid(a)&&VisagismMapping.valid(b))
            canvas.drawLine(a[0],a[1],b[0],b[1],ray);
    }

    private static void buildOutline(Path path, BrowReference basis, NaturalBrowContour outline) {
        // A single closed path: no overlapping perimeter/edge lines or polygon edges.
        float[] first = outline.segment(0,true);
        path.moveTo(basis.x+basis.projectX(first[0],first[1]),
                basis.y+basis.projectY(first[0],first[1]));
        for (int i=0;i<NaturalBrowContour.STATIONS-1;i++) cubic(path,basis,outline.segment(i,true),false);
        for (int i=NaturalBrowContour.STATIONS-2;i>=0;i--) cubic(path,basis,outline.segment(i,false),true);
        cubic(path,basis,outline.headCap(),false);
        path.close();
    }

    private static void cubic(Path path, BrowReference basis, float[] p, boolean reverse) {
        int a=reverse?4:2,b=reverse?2:4,c=reverse?0:6;
        path.cubicTo(basis.x+basis.projectX(p[a],p[a+1]),basis.y+basis.projectY(p[a],p[a+1]),
                basis.x+basis.projectX(p[b],p[b+1]),basis.y+basis.projectY(p[b],p[b+1]),
                basis.x+basis.projectX(p[c],p[c+1]),basis.y+basis.projectY(p[c],p[c+1]));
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
