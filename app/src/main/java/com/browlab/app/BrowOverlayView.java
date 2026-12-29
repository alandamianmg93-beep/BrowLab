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
    private final Paint observedLine=stroke(1f);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = stroke(1f);
    private final Path path = new Path();
    private final PointF[][] sides = {new PointF[10], new PointF[10]};
    private final NaturalBrowContour[] outlines = new NaturalBrowContour[2];
    private final NaturalBrowContour[] actual = new NaturalBrowContour[2];
    private final BrowSurfaceLock[] locks=new BrowSurfaceLock[2];
    private final BrowSurfaceLock.Projected[] projected=new BrowSurfaceLock.Projected[2];
    private int visibleMask=BrowTrackingPose.BOTH, viewMode=0;
    private float[] referenceOffsets; // photo-only contrast reference, never a hair mask
    private final BrowReference.Shape[] shapes = new BrowReference.Shape[2];
    private final BrowReference[] axes = new BrowReference[2];
    private Map<Integer, PointF> observed = java.util.Collections.emptyMap();
    // Only local per-eye deltas are stored. Never hold screen-space edits across frames.
    private final Map<Integer, PointF> edits = new HashMap<>();
    private int browStyle;
    int browStyle(){return browStyle;}
    void displayStyle(int style){browStyle=style;refresh();}
    boolean chooseStyle(int style){
        if(!BrowStyle.valid(style)||!canSpace()||spacingUnavailable)return false;
        if(style==browStyle){setViewMode(0);return true;}
        finishDrag(false);
        Snapshot previous=new Snapshot(new HashMap<>(edits),spacingTarget);
        boolean locked=hasLock();
        displayStyle(style);
        if(shapes[0]==null||shapes[1]==null||(locked&&!fixDesign())){
            displayStyle(previous.style);return false;
        }
        if(history.size()>=32)history.removeFirst();
        history.addLast(previous);
        viewMode=0;construction=null;contours=true;check=false;invalidate();return true;
    }
    private final class Snapshot {
        final int style=browStyle;
        final Map<Integer,PointF> points;
        final int[] spacing;
        Snapshot(Map<Integer,PointF> points,int[] spacing){
            this.points=points;this.spacing=spacing;
        }
    }
    private final ArrayDeque<Snapshot> history=new ArrayDeque<>();
    private int[] spacingTarget;
    private boolean spacingUnavailable;
    private Runnable pauseListener;
    void onPauseChanged(Runnable listener){pauseListener=listener;}
    private void pause(boolean value){
        if(value==suspended)return;
        suspended=value;
        if(pauseListener!=null)pauseListener.run();
    }
    String spacingLabel(){
        if(spacingTarget==null)return "";
        if(spacingTarget[0]==spacingTarget[1])return " · "+spacingTarget[0]+" %";
        return " · A "+spacingTarget[0]+" % / B "+spacingTarget[1]+" %";
    }
    int[] targetSpacing(){return spacingTarget==null?null:spacingTarget.clone();}
    private void installHeads(NasalSpacing fit){
        for(int i=0;i<2;i++)for(int j=4;j<=5;j++){
            int k=i*10+j;
            edits.put(BrowReference.CHAINS[i][j],new PointF(fit.offsets[20+k],fit.offsets[k]));
        }
    }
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
        observedLine.setColor(0xB0FFFFFF);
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
        setFaceMappedToPreview(face,BrowTrackingPose.BOTH);
    }
    void setFaceMappedToPreview(Map<Integer, PointF> face,int mask) {
        observed = face;visibleMask=mask;
        spacingUnavailable=false;
        if(spacingTarget!=null&&!suspended&&!hasLock()&&active<0&&mask==3&&!face.isEmpty()){
            // Resolve absolute targets against the current nose, not yesterday's pixel deltas.
            VisagismMapping.Landmarks lm=landmarks();
            if(VisagismMapping.plane(lm,VisagismMapping.side(lm,0),VisagismMapping.side(lm,1))!=null){
                NasalSpacing fit=NasalSpacing.fit(lm,editOffsets(),spacingTarget[0],spacingTarget[1]);
                if(fit==null)spacingUnavailable=true;
                else installHeads(fit);
            }
        }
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
        outlines[side] = null;actual[side]=null;projected[side]=null;
        if((visibleMask&(1<<side))==0)return;
        if(!suspended&&locks[side]!=null){
            projected[side]=locks[side].project(rawBrow(side));
            if(projected[side]!=null&&!within(projected[side].perimeter))projected[side]=null;
        }
        BrowReference basis = axes[side];
        if (basis == null || !basis.usable()) return;
        float[] xs = new float[10], ys = new float[10];
        int[] chain = BrowReference.CHAINS[side];
        for (int i = 0; i < chain.length; i++) {
            PointF raw = observed.get(chain[i]);
            if (raw == null) return;
            if(raw.x<0||raw.y<0||raw.x>=getWidth()||raw.y>=getHeight())return;
            xs[i] = raw.x;
            ys[i] = raw.y;
        }
        // Check the unedited observation first. Dragging cannot rescue an invalid detection.
        BrowReference.Shape shape = basis.inspect(xs, ys);
        if (shape == null) return;
        if(referenceOffsets!=null){
            float[] ax=xs.clone(),ay=ys.clone();
            for(int j=0;j<10;j++){float v=referenceOffsets[side*10+j];ax[j]+=basis.projectX(0,v);ay[j]+=basis.projectY(0,v);}
            actual[side]=NaturalBrowContour.fit(basis,ax,ay);
        }else actual[side]=NaturalBrowContour.fit(basis,xs,ys);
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
            if(!suspended&&outlines[side]!=null)outlines[side]=outlines[side].styled(browStyle);
            if (outlines[side] == null) shapes[side] = null;
        }
    }

    private boolean within(float[][] p){
        for(float[] q:p)if(q[0]<0||q[1]<0||q[0]>=getWidth()||q[1]>=getHeight())return false;
        return true;
    }
    private float[][] rawBrow(int side){
        float[][] out=new float[10][];
        for(int i=0;i<10;i++){
            PointF p=observed.get(BrowReference.CHAINS[side][i]);
            if(p==null)return null;
            out[i]=new float[]{p.x,p.y};
        }
        return out;
    }
    boolean hasLock(){return locks[0]!=null||locks[1]!=null;}
    boolean hasDesign(){return browStyle!=0||hasLock()||!edits.isEmpty();}
    boolean lockActive(){return hasLock()&&!suspended;}
    int viewMode(){return viewMode;}
    void setViewMode(int value){viewMode=Math.max(0,Math.min(2,value));construction=null;invalidate();}
    void setReferenceOffsets(float[] offsets){
        referenceOffsets=BrowDesignHandoff.valid(offsets)?offsets.clone():null;refresh();
    }
    boolean fixDesign(){
        if(faded||spacingUnavailable||visibleMask!=BrowTrackingPose.BOTH||suspended||shapes[0]==null||shapes[1]==null)return false;
        VisagismMapping.Side a=VisagismMapping.side(landmarks(),0),b=VisagismMapping.side(landmarks(),1);
        VisagismMapping.Plane plane=VisagismMapping.plane(landmarks(),a,b);
        if(plane==null)return false;
        BrowSurfaceLock first=BrowSurfaceLock.capture(rawBrow(0),a,outlines[0],plane);
        BrowSurfaceLock second=BrowSurfaceLock.capture(rawBrow(1),b,outlines[1],plane);
        if(first==null||second==null)return false;
        finishDrag(false);editing=false;locks[0]=first;locks[1]=second;viewMode=0;
        refresh();return true;
    }
    void unfixDesign(){
        locks[0]=locks[1]=null;projected[0]=projected[1]=null;refresh();
    }
    private void refresh(){setFaceMappedToPreview(observed,visibleMask);}
    String referenceStatus() {
        if(suspended)return "Realineando"+BrowStyle.suffix(browStyle)+spacingLabel()+" · mira de frente";
        if(spacingUnavailable)return "Entrecejo fuera de rango · mira de frente";
        if(!contours&&!points&&mappingGroups==0)return "Guías y puntos ocultos";
        if(lockActive()){
            boolean any=projected[0]!=null||projected[1]!=null;
            if(!any)return "Diseño no alineado · vuelve al frente";
            if(visibleMask!=BrowTrackingPose.BOTH)return "Perfil · diseño fijado en ceja visible (estimado)";
            if(projected[0]==null||projected[1]==null)return "Diseño parcial · falta una ceja";
            if(viewMode==1)return "Referencia anatómica · diseño fijado oculto";
            return viewMode==2?"Blanco: actual · color: diseño fijado":"Diseño fijado"+BrowStyle.suffix(browStyle)+spacingLabel()+" · registro estimado";
        }
        if(shapes[0]==null&&shapes[1]==null)return "Cejas inciertas · vuelve al frente";
        if(visibleMask!=BrowTrackingPose.BOTH||shapes[0]==null||shapes[1]==null)
            return "Perfil · referencia de la ceja visible, no bilateral";
        if(browStyle!=0&&viewMode!=1)return BrowStyle.NAMES[browStyle]+spacingLabel()+" · simulación";
        if(spacingTarget!=null)return "Entrecejo"+spacingLabel()+" · simulación";
        if(!edits.isEmpty())return "Propuesta / ajuste · sin validar para depilar";
        if(mappingGroups>0&&VisagismMapping.plane(landmarks(),VisagismMapping.side(landmarks(),0),VisagismMapping.side(landmarks(),1))==null)
            return "Contorno visible · medidas bilaterales requieren frente";
        return editing?"Edición activa · arrastra un punto":"Ceja actual · referencia anatómica estimada";
    }

    /** Brief uncertainty: hide old pixels without losing the approved mesh
     * attachments. A real tracking discontinuity still suspends the design. */
    void hideUncertain(){
        finishDrag(false);observed=java.util.Collections.emptyMap();construction=null;
        shapes[0]=shapes[1]=null;projected[0]=projected[1]=null;invalidate();
    }
    public void clearFace() {
        finishDrag(false);
        if (hasDesign() || !history.isEmpty()) pause(true);
        construction=null;
        observed = java.util.Collections.emptyMap();
        shapes[0] = shapes[1] = null;
        projected[0]=projected[1]=null;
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
    void setEditing(boolean value) { finishDrag(false); if(value&&hasLock())unfixDesign(); editing = value; }
    boolean hasSuspendedEdits() { return suspended; }
    // Separate live frames from photo remapping and internal refreshes. Only the
    // camera pipeline can re-arm edits after LiveContinuity returns TRACKING.
    void presentTrackedFace(Map<Integer,PointF> face,int mask){
        setFaceMappedToPreview(face,mask);
        if(suspended&&mask==BrowTrackingPose.BOTH)resumeEdits();
    }
    boolean resumeEdits() {
        if(faded||visibleMask!=BrowTrackingPose.BOTH||shapes[0]==null||shapes[1]==null)return false;
        if(!suspended||VisagismMapping.plane(landmarks(),VisagismMapping.side(landmarks(),0),
                VisagismMapping.side(landmarks(),1))==null)return false;
        // Validate before notifying the UI. Do not publish a failed recovery.
        suspended=false;refresh();
        if(spacingUnavailable||shapes[0]==null||shapes[1]==null||
                (hasLock()&&(projected[0]==null||projected[1]==null))){
            suspended=true;refresh();return false;
        }
        if(pauseListener!=null)pauseListener.run();
        construction=null;invalidate();return true;
    }
    boolean isShowingContours(){return contours;}
    boolean isShowingPoints(){return points;}
    boolean isEditing(){return editing;}
    void setShowContours(boolean value) { contours = value; invalidate(); }
    void setShowPoints(boolean value) { finishDrag(false); points = value; invalidate(); }
    void setMappingGroups(int value) { mappingGroups=value&BrowConstruction.ALL; invalidate(); }
    int mappingGroups(){return mappingGroups;}
    private int startMode;
    void setStartMode(int mode){startMode=mode;invalidate();}
    int startMode(){return startMode;}
    private boolean guide(BrowConstruction.Segment s){
        if(s.kind==BrowConstruction.Kind.BRIDGE)return startMode!=1&&startMode!=3;
        if(s.kind!=BrowConstruction.Kind.START)return true;
        if(startMode==2)return false;
        if(startMode==0||startMode==4)return true;
        for(int i:BrowReference.INNER){
            PointF p=observed.get(i);
            if(p!=null&&Math.hypot(p.x-s.a[0],p.y-s.a[1])<.1)return startMode==3;
        }
        return startMode==1;
    }
    void setTailMode(int mode){tailMode=Math.max(0,Math.min(2,mode));construction=null;invalidate();}
    int tailMode(){return tailMode;}
    float calibrationMm(){return calibrationMm;}
    void setCalibrationMm(float mm){calibrationMm=mm;}
    private VisagismMapping.Landmarks landmarks(){
        return index->{PointF p=observed.get(index);return p==null?null:new float[]{p.x,p.y};};
    }
    BrowConstruction.Result construction(){
        if(suspended||spacingUnavailable||faded||lockActive()||visibleMask!=BrowTrackingPose.BOTH||shapes[0]==null||shapes[1]==null)return null;
        if(construction==null)construction=BrowConstruction.compute(landmarks(),viewMode==1?actual:outlines,tailMode);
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

    // Preview is drawn in isolation. Cancelling never modifies a lock, edits or history.
    private int[] spacingPreview;
    private final Paint nasalGuide=stroke(1.15f);
    private final Paint chosenGuide=stroke(1.3f);
    private float[] editOffsets(){
        float[] base=new float[40];
        for(int i=0;i<2;i++)for(int j=0;j<10;j++){
            PointF p=edits.get(BrowReference.CHAINS[i][j]);
            if(p!=null){base[10*i+j]=p.y;base[20+10*i+j]=p.x;}
        }
        return base;
    }
    int sideOnLeft(){
        return axes[0]!=null&&axes[1]!=null&&axes[0].x>axes[1].x?1:0;
    }
    boolean canSpace(){
        if(faded||suspended||visibleMask!=3||observed.isEmpty()||shapes[0]==null||shapes[1]==null)return false;
        VisagismMapping.Landmarks lm=landmarks();
        return VisagismMapping.plane(lm,VisagismMapping.side(lm,0),VisagismMapping.side(lm,1))!=null;
    }
    int[] currentSpacing(){
        if(!canSpace())return null;
        BrowConstruction.Result r=BrowConstruction.compute(landmarks(),outlines,tailMode);
        if(r==null)return null;
        int[] values=new int[2];
        for(int i=0;i<2;i++){
            VisagismMapping.Side s=r.side[i];
            float h=r.plane.horizontal(s.point(s.alaU,s.alaV));
            if(Math.abs(h)<1)return null;
            values[i]=Math.round(100*r.plane.horizontal(BrowConstruction.mid(r.points[i].hu,r.points[i].hl))/h);
        }
        return values;
    }
    void previewSpacing(int[] value){spacingPreview=value==null?null:value.clone();invalidate();}
    NasalSpacing getSpacing(int[] requested){
        return !canSpace()?null:NasalSpacing.fit(landmarks(),editOffsets(),requested[0],requested[1]);
    }
    boolean applySpacing(int[] requested){
        NasalSpacing fit=getSpacing(requested);
        if(fit==null)return false;
        Map<Integer,PointF> previous=new HashMap<>(edits);
        boolean locked=lockActive();
        int[] oldTarget=spacingTarget;
        spacingTarget=requested.clone();
        installHeads(fit);
        refresh();
        if(shapes[0]==null||shapes[1]==null||(locked&&!fixDesign())){
            spacingTarget=oldTarget;edits.clear();edits.putAll(previous);refresh();return false;
        }
        if(history.size()>=32)history.removeFirst();
        history.addLast(new Snapshot(previous,oldTarget));
        viewMode=0;construction=null;contours=true;check=false;
        invalidate();return true;
    }
    private void drawSpacing(Canvas canvas){
        NasalSpacing data=getSpacing(spacingPreview);
        if(data==null){
            Paint info=new Paint(Paint.ANTI_ALIAS_FLAG);
            info.setTextSize(dp(14));info.setColor(0xffffcc55);info.setTextAlign(Paint.Align.CENTER);
            info.setShadowLayer(4,0,0,0xff000000);
            canvas.drawText("Revisa la posición o ajusta el porcentaje",getWidth()*.5f,getHeight()*.36f,info);
            return;
        }
        nasalGuide.setColor(0xceffffff);chosenGuide.setColor(0xff50f1df);
        VisagismMapping.Plane plane=data.plane;
        for(int i=0;i<2;i++){
            NaturalBrowContour c=data.curves[i].styled(browStyle);
            VisagismMapping.Side r=data.sides[i];
            float[] nose=r.point(r.alaU,r.alaV);
            float[] h=r.point(c.u[0],c.center[0]);
            float top=plane.vertical(h)-r.eye.length*(c.radius[0]+.105f);
            float[] p=plane.point(data.alar[i],top),q=plane.point(data.goal[i],top);
            float[] base=plane.point(data.goal[i],plane.vertical(nose));
            canvas.drawLine(nose[0],nose[1],p[0],p[1],nasalGuide);
            canvas.drawLine(base[0],base[1],q[0],q[1],chosenGuide);
            canvas.drawCircle(nose[0],nose[1],dp(3),nasalGuide);
            path.rewind();buildOutline(path,r.eye,c);
            canvas.drawPath(path,halo);canvas.drawPath(path,chosenGuide);
            canvas.drawCircle(h[0],h[1],dp(3.5f),chosenGuide);
        }
    }

    boolean applyReviewedProposal(BrowDesignHandoff.Reviewed review){
        int oldStyle=browStyle;
        browStyle=review.style;
        if(!applyReviewedProposal(review.offsets)){displayStyle(oldStyle);return false;}
        spacingTarget=review.spacing==null?null:review.spacing.clone();
        refresh();
        if(spacingUnavailable||shapes[0]==null||shapes[1]==null){
            resetAdjustments();return false;
        }
        return true;
    }
    boolean applyReviewedProposal(float[] offsets) {
        if (!BrowDesignHandoff.valid(offsets) || faded || observed.isEmpty() || visibleMask!=BrowTrackingPose.BOTH
                || shapes[0] == null || shapes[1] == null) return false;
        finishDrag(false);unfixDesign();
        Map<Integer, PointF> old = new HashMap<>(edits);
        boolean wasSuspended = suspended;
        int[] oldTarget=spacingTarget;spacingTarget=null;
        edits.clear();
        pause(false);
        for (int side=0;side<2;side++) for(int j=0;j<10;j++) {
            float offset=offsets[side*10+j];
            float du=offsets.length==40?offsets[20+side*10+j]:0;
            if (offset!=0||du!=0) edits.put(BrowReference.CHAINS[side][j],new PointF(du,offset));
        }
        refresh();
        if (shapes[0]==null || shapes[1]==null) {
            edits.clear(); edits.putAll(old); spacingTarget=oldTarget;pause(wasSuspended);
            refresh();
            return false;
        }
        history.clear();
        return true;
    }

    void resetAdjustments() {
        finishDrag(false);locks[0]=locks[1]=null;projected[0]=projected[1]=null;viewMode=0;
        edits.clear();
        history.clear();spacingTarget=null;browStyle=0;
        pause(false);
        refresh();
    }
    void undo() {
        if (history.isEmpty() || suspended) return;
        finishDrag(false);if(hasLock())unfixDesign();
        edits.clear();
        Snapshot previous=history.removeLast();spacingTarget=previous.spacing;browStyle=previous.style;edits.putAll(previous.points);
        refresh();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (observed.isEmpty()) return;
        if(spacingPreview!=null){drawSpacing(canvas);return;}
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
        if(suspended||spacingUnavailable)return;
        if(!faded&&mappingGroups>0&&!lockActive())drawIndependentMapping(canvas);
        if(!faded&&mappingGroups>0&&lockActive())drawFixedConstruction(canvas);
        for(int side=0;side<2;side++){
            if((visibleMask&(1<<side))==0)continue;
            boolean design=hasDesign()&&!suspended;
            boolean showActual=!design||viewMode!=0;
            boolean showDesign=design&&viewMode!=1;
            if(contours&&showActual&&actual[side]!=null){
                path.rewind();buildOutline(path,axes[side],actual[side]);
                canvas.drawPath(path,halo);canvas.drawPath(path,design?observedLine:line);
            }
            // A fixed target never falls back to the instantaneous fitted shape
            // when one attachment fails. The live measurement stays separate.
            if(showDesign&&lockActive()&&projected[side]!=null){
                if(contours){path.rewind();polygon(path,projected[side].perimeter);canvas.drawPath(path,halo);canvas.drawPath(path,line);}
                if(!faded&&points)for(float[] p:projected[side].markers)marker(canvas,p,2.4f);
            }else if(!lockActive()&&showDesign&&contours&&outlines[side]!=null){
                path.rewind();buildOutline(path,axes[side],outlines[side]);canvas.drawPath(path,halo);canvas.drawPath(path,line);
            }
            if(!lockActive()&&shapes[side]!=null&&!faded&&(points||
                    (visibleMask!=BrowTrackingPose.BOTH&&(mappingGroups&BrowConstruction.CROSSES)!=0))){
                if(editing&&points){
                    for(int i=0;i<10;i++){
                        PointF p=sides[side][i];float radius=dp(shapes[side].anchor(i)?2.8f:1.5f);
                        canvas.drawCircle(p.x,p.y,radius,dot);canvas.drawCircle(p.x,p.y,radius,rim);
                    }
                }else{
                    NaturalBrowContour c=viewMode==1&&actual[side]!=null?actual[side]:outlines[side];
                    if(c==null)continue;
                    VisagismMapping.Plane plane=visibleMask==3?VisagismMapping.plane(landmarks(),
                        VisagismMapping.side(landmarks(),0),VisagismMapping.side(landmarks(),1)):null;
                    float arch=VisagismMapping.apex(c,axes[side],plane)[0],tail=c.u[0]+(c.u[4]-c.u[0])*.91f;
                    float[][] m=new float[6][];int k=0;
                    for(boolean upper:new boolean[]{true,false})for(float u:new float[]{c.u[0],arch,tail}){
                        float v=BrowConstruction.edge(c,u,upper);
                        m[k++]=new float[]{axes[side].x+axes[side].projectX(u,v),axes[side].y+axes[side].projectY(u,v)};
                    }
                    if(visibleMask!=BrowTrackingPose.BOTH&&(mappingGroups&BrowConstruction.CROSSES)!=0)drawLocal(canvas,m);
                    for(float[] p:m)marker(canvas,p,2.4f);
                }
            }
        }
    }
    private static void polygon(Path path,float[][] points){
        path.moveTo(points[0][0],points[0][1]);
        for(int i=1;i<points.length;i++)path.lineTo(points[i][0],points[i][1]);path.close();
    }
    private void drawLocal(Canvas canvas,float[][] m){
        for(int i:new int[]{0,1,3,4})canvas.drawLine(m[i][0],m[i][1],m[i+1][0],m[i+1][1],ray);
        for(int i=0;i<3;i++)canvas.drawLine(m[i][0],m[i][1],m[i+3][0],m[i+3][1],ray);
    }
    private void drawFixedConstruction(Canvas canvas){
        if(viewMode==1)return;
        for(BrowSurfaceLock.Projected p:projected){
            if(p==null)continue;
            if((mappingGroups&BrowConstruction.CROSSES)!=0){drawLocal(canvas,p.markers);for(float[] q:p.markers)marker(canvas,q,1.8f);}
            if((mappingGroups&BrowConstruction.INNER)!=0){
                int edge=(p.perimeter.length-1)/9*4;
                float[] last=null;
                for(int i=0;i<=edge;i++){
                    float[] q=BrowConstruction.mid(p.perimeter[i],p.perimeter[2*edge-i]);
                    if(last!=null)canvas.drawLine(last[0],last[1],q[0],q[1],ray);last=q;
                }
            }
        }
        // Bilateral levels and X are based on the projected fixed anchors,
        // not the independently refitted instant contour. Hide them in profile.
        if(visibleMask==3&&projected[0]!=null&&projected[1]!=null){
            VisagismMapping.Side a=VisagismMapping.side(landmarks(),0),b=VisagismMapping.side(landmarks(),1);
            VisagismMapping.Plane plane=VisagismMapping.plane(landmarks(),a,b);
            if(plane==null)return;
            float[][] m=projected[0].markers,n=projected[1].markers;
            if((mappingGroups&BrowConstruction.AXES)!=0){
                markChosenStart(canvas,plane,0,m[0],m[3]);markChosenStart(canvas,plane,1,n[0],n[3]);
                BrowConstruction.Result ref=BrowConstruction.compute(landmarks(),actual,tailMode);
                if(ref!=null)for(BrowConstruction.Segment q:ref.segments)
                    if(q.group==BrowConstruction.AXES&&guide(q))canvas.drawLine(q.a[0],q.a[1],q.b[0],q.b[1],ray);
            }
            if((mappingGroups&BrowConstruction.LEVELS)!=0){
                float from=Math.min(plane.horizontal(m[2]),plane.horizontal(n[2]));
                float to=Math.max(plane.horizontal(m[2]),plane.horizontal(n[2]));
                for(int k:new int[]{0,1,3}){
                    float v=(plane.vertical(m[k])+plane.vertical(n[k]))*.5f;
                    float[] l=plane.point(from,v),r=plane.point(to,v);
                    canvas.drawLine(l[0],l[1],r[0],r[1],ray);
                }
            }
            if((mappingGroups&BrowConstruction.CROSSES)!=0){
                for(int k:new int[]{0,1}){
                    canvas.drawLine(m[3][0],m[3][1],n[k][0],n[k][1],ray);
                    canvas.drawLine(n[3][0],n[3][1],m[k][0],m[k][1],ray);
                    marker(canvas,BrowConstruction.intersect(m[3],n[k],n[3],m[k]),1.8f);
                }
            }
        }
    }

    private void markChosenStart(Canvas canvas,VisagismMapping.Plane plane,int side,float[] upper,float[] lower){
        if(spacingTarget==null||viewMode==1||(mappingGroups&BrowConstruction.AXES)==0)return;
        float[] ala=landmarks().get(BrowReference.ALA[side]);
        if(!VisagismMapping.valid(ala))return;
        float[] head=BrowConstruction.mid(upper,lower);
        float h=plane.horizontal(head);
        float[] top=plane.point(h,plane.vertical(upper)-.035f*plane.span);
        float[] base=plane.point(h,plane.vertical(ala));
        chosenGuide.setColor(0xffffcf57);
        canvas.drawLine(top[0],top[1],base[0],base[1],chosenGuide);
        canvas.drawCircle(head[0],head[1],dp(3.5f),chosenGuide);
    }

    private void drawIndependentMapping(Canvas canvas) {
        BrowConstruction.Result data=construction();
        if(data==null)return;
        int alpha=ray.getAlpha();
        for(BrowConstruction.Segment segment:data.segments){
            if((mappingGroups&segment.group)==0||!guide(segment))continue;
            boolean auxiliary=segment.kind==BrowConstruction.Kind.CUPID_TAIL
                    ||segment.kind==BrowConstruction.Kind.TWO_THIRDS
                    ||segment.kind==BrowConstruction.Kind.LIMBUS;
            ray.setAlpha(auxiliary?Math.round(alpha*.58f):alpha);
            canvas.drawLine(segment.a[0],segment.a[1],segment.b[0],segment.b[1],ray);
        }
        ray.setAlpha(alpha);
        for(int i=0;i<2;i++)markChosenStart(canvas,data.plane,i,data.points[i].hu,data.points[i].hl);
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
            history.addLast(new Snapshot(beforeDrag,spacingTarget));
            if(active==BrowReference.CHAINS[activeSide][4]||active==BrowReference.CHAINS[activeSide][5])
                spacingTarget=null;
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
        if (!editing || check || faded || suspended || visibleMask!=3 || hasLock() || !points || observed.isEmpty()) return false;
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
