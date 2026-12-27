package com.browlab.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import java.util.ArrayList;
import java.util.Comparator;

/** Interactive estimated surface; texture is sampled only from the selected image. */
final class MeshInspectionView extends View {
    private final RelativeFaceMesh mesh;
    private final Bitmap source;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Path path=new Path();
    private final Matrix matrix=new Matrix();
    private final ScaleGestureDetector pinch;
    private float yaw,pitch,zoom=1,xDown,yDown;
    private boolean textured;
    private static final class Triangle {
        int a,b,c;
        float z;
        Triangle(int a,int b,int c,float z){ this.a=a;this.b=b;this.c=c;this.z=z; }
    }

    MeshInspectionView(Context ctx,RelativeFaceMesh mesh,Bitmap source) {
        super(ctx);
        this.mesh=mesh;
        this.source=source;
        setBackgroundColor(0xFF09121B);
        setContentDescription("Superficie facial estimada. Arrastra para girar y pellizca para ampliar.");
        pinch=new ScaleGestureDetector(ctx,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(ScaleGestureDetector detector){
                zoom=Math.max(.65f,Math.min(2.8f,zoom*detector.getScaleFactor()));
                invalidate(); return true;
            }
        });
    }
    void setTextured(boolean value){textured=value;invalidate();}
    void reset(){yaw=0;pitch=0;zoom=1;invalidate();}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float[][] pts=mesh.rotate(yaw,pitch);
        float scale=Math.min(getWidth(),getHeight())*.85f*zoom;
        float[][] screen=new float[pts.length][2];
        for(int i=0;i<pts.length;i++){
            screen[i][0]=getWidth()*.5f+pts[i][0]*scale;
            screen[i][1]=getHeight()*.5f+pts[i][1]*scale;
        }
        ArrayList<Triangle> ordered=new ArrayList<>();
        int[] faces=FaceTopology.TRIANGLES;
        for(int i=0;i<faces.length;i+=3){
            int a=faces[i],b=faces[i+1],c=faces[i+2];
            if(!mesh.observedTriangle(a,b,c) || RelativeFaceMesh.signedArea(pts[a],pts[b],pts[c])>=-1e-7f) continue;
            ordered.add(new Triangle(a,b,c,(pts[a][2]+pts[b][2]+pts[c][2])/3));
        }
        ordered.sort(Comparator.comparingDouble(t -> -t.z));
        for(Triangle t:ordered){
            float[] a=screen[t.a],b=screen[t.b],c=screen[t.c];
            path.rewind();path.moveTo(a[0],a[1]);path.lineTo(b[0],b[1]);path.lineTo(c[0],c[1]);path.close();
            float[] va=pts[t.a],vb=pts[t.b],vc=pts[t.c];
            float ux=vb[0]-va[0],uy=vb[1]-va[1],uz=vb[2]-va[2];
            float vx=vc[0]-va[0],vy=vc[1]-va[1],vz=vc[2]-va[2];
            float nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
            float norm=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
            int light=Math.round(110+105*Math.max(0,-nz/Math.max(norm,1e-8f)));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(light*2/3,light*5/6,light));
            canvas.drawPath(path,paint);
            if(textured && source!=null && !source.isRecycled()){
                float[] src={mesh.vertices[t.a][0],mesh.vertices[t.a][1],
                        mesh.vertices[t.b][0],mesh.vertices[t.b][1],mesh.vertices[t.c][0],mesh.vertices[t.c][1]};
                float[] dst={a[0],a[1],b[0],b[1],c[0],c[1]};
                if(matrix.setPolyToPoly(src,0,dst,0,3)){
                    int save=canvas.save();
                    canvas.clipPath(path);
                    paint.setAlpha(255);
                    canvas.drawBitmap(source,matrix,paint);
                    canvas.restoreToCount(save);
                }
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(.65f);
                paint.setColor(0x444DDFEA);
                canvas.drawPath(path,paint);
            }
            // Draw only mesh edges belonging to a detected brow region, in
            // the same depth order as the triangles. Nearer triangles can hide them.
            paint.setColor(0xEE43E4F1);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.3f,getResources().getDisplayMetrics().density));
            referenceEdge(canvas,t.a,t.b,screen);
            referenceEdge(canvas,t.b,t.c,screen);
            referenceEdge(canvas,t.c,t.a,screen);
        }
    }

    private void referenceEdge(Canvas canvas,int a,int b,float[][] screen){
        for (int[] chain : BrowReference.CHAINS) {
            for (int i=0;i<chain.length;i++){
                int x=chain[i],y=chain[(i+1)%chain.length];
                if ((a==x&&b==y)||(a==y&&b==x)){
                    canvas.drawLine(screen[a][0],screen[a][1],screen[b][0],screen[b][1],paint);
                    return;
                }
            }
        }
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        pinch.onTouchEvent(event);
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                xDown=event.getX();yDown=event.getY();return true;
            case MotionEvent.ACTION_MOVE:
                if(event.getPointerCount()==1&&!pinch.isInProgress()){
                    yaw=Math.max(-1.13f,Math.min(1.13f,yaw+(event.getX()-xDown)*.008f));
                    pitch=Math.max(-.6f,Math.min(.6f,pitch-(event.getY()-yDown)*.008f));
                }
                xDown=event.getX();yDown=event.getY();invalidate();return true;
            case MotionEvent.ACTION_POINTER_UP:
                int i=event.getActionIndex()==0?1:0;
                if(i<event.getPointerCount()){xDown=event.getX(i);yDown=event.getY(i);}
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);performClick();return true;
            default:return true;
        }
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
