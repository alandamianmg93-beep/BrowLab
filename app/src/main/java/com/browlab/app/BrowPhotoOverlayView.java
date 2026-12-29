package com.browlab.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.RectF;
import org.json.JSONArray;
import java.util.HashMap;
import java.util.Map;

/** The image and its references use the same fit or zoom transform. */
public final class BrowPhotoOverlayView extends BrowOverlayView {
    private final Bitmap image;
    private final Map<Integer,PointF> source = new HashMap<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF destination = new RectF();
    private int focus = -1;
    void spacingCrop(){
        focus=-2;
        setOnClickListener(null);
    }
    private float[] proposed;
    private boolean proposalInstalled;
    private PhotoFinish[] patches;
    private SavedBrow saved;
    private int effect;
    void setPatches(PhotoFinish[] value){patches=value;effect=0;saved=null;invalidate();}
    void setEffect(int value){effect=value;saved=null;invalidate();}
    boolean alternate(){return effect!=0||saved!=null;}
    void compareSaved(SavedBrow b){effect=0;saved=b;invalidate();}
    private void drawSaved(Canvas canvas){
        Paint stroke=new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);stroke.setColor(0xffc3a3ff);
        stroke.setStrokeWidth(getResources().getDisplayMetrics().density*1.4f);
        for(int s=0;s<2;s++){
            PointF a=source.get(BrowReference.INNER[s]),b=source.get(BrowReference.OUTER[s]);
            if(a==null||b==null)continue;
            BrowReference eye=new BrowReference(a.x*destination.width(),a.y*destination.height(),
                    b.x*destination.width(),b.y*destination.height());
            android.graphics.Path path=new android.graphics.Path();
            float[] q=saved.points[s];
            for(int j=0;j<q.length;j+=2){
                float x=destination.left+eye.x+eye.projectX(q[j],q[j+1]);
                float y=destination.top+eye.y+eye.projectY(q[j],q[j+1]);
                if(j==0)path.moveTo(x,y);else path.lineTo(x,y);
            }
            path.close();canvas.drawPath(path,stroke);
        }
    }

    public BrowPhotoOverlayView(Context context, Bitmap bitmap, JSONArray points) {
        super(context);
        image = bitmap;
        for (int i = 0; i < points.length(); i++) {
            JSONArray p = points.optJSONArray(i);
            if (p == null) continue;
            float x = (float) p.optDouble(0,Double.NaN), y = (float) p.optDouble(1,Double.NaN);
            if (x >= 0 && x <= 1 && y >= 0 && y <= 1) source.put(i, new PointF(x,y));
        }
        setPalette(0xFF55E8F2,0xFFFFD166);
        setStrokeWidthDp(1f);
        setContentDescription("Fotografía con referencias faciales. Toca para ampliar cada ceja.");
        setOnClickListener(v -> {
            focus = focus == 1 ? -1 : focus + 1;
            remap();
        });
    }

    void showProposal(float[] offsets) {showProposal(offsets,0);}
    void showProposal(float[] offsets,int style) {
        proposed=BrowDesignHandoff.valid(offsets)?offsets.clone():null;
        proposalInstalled=false;
        resetAdjustments();
        if(proposed!=null)displayStyle(style);
        focus=-1;
        remap();
    }
    boolean isProposalInstalled() { return proposalInstalled; }
    // A valid zero-offset solution is still a reviewed candidate. This keeps
    // the three comparison modes correctly labelled when no change improves it.
    @Override boolean hasDesign() { return proposalInstalled||super.hasDesign(); }

    @Override public boolean onTouchEvent(android.view.MotionEvent event) {
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP) performClick();
        return true;
    }
    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) { remap(); }

    private void remap() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || image.isRecycled()) return;
        float scale = Math.min((float)w / image.getWidth(), (float)h / image.getHeight());
        float cx = .5f, cy = .5f;
        if(focus==-2){
            PointF a=source.get(BrowReference.CHAINS[0][0]),b=source.get(BrowReference.CHAINS[1][0]);
            PointF n=source.get(1);
            if(a!=null&&b!=null&&n!=null){
                float l=Math.abs(a.x-b.x)*image.getWidth();
                float high=Math.min(a.y,b.y)*image.getHeight()-.18f*l;
                float low=n.y*image.getHeight()+.20f*l;
                if(l>1&&low>high){
                    scale=Math.max(scale,Math.min(w/(l*1.22f),h/(low-high)));
                    cx=(a.x+b.x)*.5f;cy=(high+low)*.5f/image.getHeight();
                }
            }
        }
        if (focus >= 0) {
            PointF start = source.get(BrowReference.CHAINS[focus][BrowReference.HEAD]);
            PointF tail = source.get(BrowReference.CHAINS[focus][BrowReference.TAIL]);
            if (start != null && tail != null && Math.abs(start.x-tail.x) > .015f) {
                scale = Math.min(scale * 8, Math.max(scale,
                        Math.min(w*.62f,h*.75f) / (Math.abs(start.x-tail.x)*image.getWidth())));
                cx = (start.x+tail.x)*.5f;
                cy = (start.y+tail.y)*.5f;
            }
        }
        float width = image.getWidth()*scale, height = image.getHeight()*scale;
        float x = w*.5f - cx*width, y = h*.5f - cy*height;
        destination.set(x,y,x+width,y+height);
        Map<Integer,PointF> mapped = new HashMap<>();
        for (Map.Entry<Integer,PointF> item : source.entrySet()) {
            PointF p = item.getValue();
            mapped.put(item.getKey(),new PointF(x+p.x*width,y+p.y*height));
        }
        setFaceMappedToPreview(mapped);
        if (proposed!=null && !proposalInstalled && focus<0)
            proposalInstalled=applyReviewedProposal(proposed);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (image.isRecycled()) return;
        canvas.drawBitmap(image,null,destination,paint);
        if(effect!=0&&patches!=null&&effect!=3)for(PhotoFinish patch:patches){
            if(patch==null)continue;
            Bitmap b=effect==1?patch.zones:patch.finish;
            float sx=destination.width()/image.getWidth(),sy=destination.height()/image.getHeight();
            float x=destination.left+patch.x*sx,y=destination.top+patch.y*sy;
            canvas.drawBitmap(b,null,new RectF(x,y,x+sx*b.getWidth(),y+sy*b.getHeight()),paint);
        }
        if(effect==0||effect==1)super.onDraw(canvas);
        if(saved!=null)drawSaved(canvas);
    }
}
