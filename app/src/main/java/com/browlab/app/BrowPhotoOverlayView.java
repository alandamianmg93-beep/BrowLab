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
    private float[] proposed;
    private boolean proposalInstalled;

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

    void showProposal(float[] offsets) {
        proposed=BrowDesignHandoff.valid(offsets)?offsets.clone():null;
        proposalInstalled=false;
        resetAdjustments();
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
        super.onDraw(canvas);
    }
}
