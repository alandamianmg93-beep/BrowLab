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
    private int mappingGroups, tailMode=BrowConstruction.NASAL;
    private float calibrationMm=Float.NaN;
    private BrowConstruction.Result construction;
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
        construction=null;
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
        construction=null;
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
        if (!contours && !points && mappingGroups==0) return "Guías y puntos ocultos";
        if (shapes[0] == null && shapes[1] == null) return "Cejas inciertas · vuelve al frente";
        if (shapes[0] == null || shapes[1] == null) return "Solo una ceja evaluable · referencia";
        if (!edits.isEmpty()) return "Ajuste manual · sin validar para depilar";
        if (mappingGroups>0) {
            VisagismMapping.Landmarks lm=index->{PointF p=observed.get(index);return p==null?null:new float[]{p.x,p.y};};
            if (VisagismMapping.plane(lm,VisagismMapping.side(lm,0),VisagismMapping.side(lm,1))==null)
                return "Contorno visible · visagismo bilateral requiere frente";
        }
        return editing ? "Edición activa · arrastra un punto" : "Contornos suaves · referencia anatómica";
    }

    public void clearFace() {
        finishDrag(false);
        if (!edits.isEmpty() || !history.isEmpty()) suspended = true;
        construction=null;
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
    boolean isShowingContours(){return contours;}
    boolean isShowingPoints(){return points;}
    boolean isEditing(){return editing;}
    void setShowContours(boolean value) { contours = value; invalidate(); }
    void setShowPoints(boolean value) { finishDrag(false); points = value; invalidate(); }
    void setMappingGroups(int value) { mappingGroups=value&BrowConstruction.ALL; invalidate(); }
    int mappingGroups(){return mappingGroups;}
    void setTailMode(int mode){tailMode=Math.max(0,Math.min(2,mode));construction=null;invalidate();}
    int tailMode(){return tailMode;}
    float calibrationMm(){return calibrationMm;}
    void setCalibrationMm(float mm){calibrationMm=mm;}
    private VisagismMapping.Landmarks landmarks(){
        return index->{PointF p=observed.get(index);return p==null?null:new float[]{p.x,p.y};};
    }
    BrowConstruction.Result construction(){
        if(faded||shapes[0]==null||shapes[1]==null)return null;
        if(construction==null)construction=BrowConstruction.compute(landmarks(),outlines,tailMode);
        return construction;
    }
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
        if (!faded && mappingGroups>0) drawIndependentMapping(canvas);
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
                if(editing) {
                    // Raw draggable handles are distinct from the measured six
                    // construction points, which lie on the rendered curve.
                    for (int i=0; i<10; i++) {
                        PointF p = chain[i];
                        float radius = dp(shape.anchor(i) ? 2.8f : 1.5f);
                        canvas.drawCircle(p.x,p.y,radius,dot);
                        canvas.drawCircle(p.x,p.y,radius,rim);
                    }
                } else {
                    NaturalBrowContour c=outlines[side];
                    if(c!=null) {
                        float arch=VisagismMapping.apex(c)[0];
                        float tail=c.u[0]+(c.u[4]-c.u[0])*.91f;
                        for(float u:new float[]{c.u[0],arch,tail})
                            for(boolean upper:new boolean[]{true,false}) {
                                float v=BrowConstruction.edge(c,u,upper);
                                marker(canvas,new float[]{axes[side].x+axes[side].projectX(u,v),
                                        axes[side].y+axes[side].projectY(u,v)},2.4f);
                            }
                    }
                }
            }
        }
    }

    private void drawIndependentMapping(Canvas canvas) {
        BrowConstruction.Result data=construction();
        if(data==null)return;
        int alpha=ray.getAlpha();
        for(BrowConstruction.Segment segment:data.segments){
            if((mappingGroups&segment.group)==0)continue;
            boolean auxiliary=segment.kind==BrowConstruction.Kind.CUPID_TAIL
                    ||segment.kind==BrowConstruction.Kind.TWO_THIRDS
                    ||segment.kind==BrowConstruction.Kind.LIMBUS;
            ray.setAlpha(auxiliary?Math.round(alpha*.58f):alpha);
            canvas.drawLine(segment.a[0],segment.a[1],segment.b[0],segment.b[1],ray);
        }
        ray.setAlpha(alpha);
        if((mappingGroups&BrowConstruction.CROSSES)!=0){
            for(BrowConstruction.Points p:data.points)
                for(float[] point:p.six())marker(canvas,point,1.8f);
            marker(canvas,data.shortCross,1.8f);marker(canvas,data.longCross,1.8f);
        }
    }
    private void marker(Canvas canvas,float[] p,float radius){
        if(!VisagismMapping.valid(p))return;
        canvas.drawCircle(p[0],p[1],dp(radius),dot);
        canvas.drawCircle(p[0],p[1],dp(radius),rim);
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
