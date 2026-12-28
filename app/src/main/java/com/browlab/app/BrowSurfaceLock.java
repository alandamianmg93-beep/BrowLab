package com.browlab.app;

import java.util.ArrayList;
import java.util.List;

/**
 * A reviewed curve attached to the observed brow mesh strip, not a fixed
 * screen overlay. Coordinates are stored as barycentric weights on local
 * triangles and reprojected on new estimated landmarks, including lateral
 * views. This is a deformable, projected surface approximation, NOT a
 * calibrated 3D reconstruction or a hair segmentation model.
 */
final class BrowSurfaceLock {
    // Triangles connect corresponding top and bottom chain stations.
    private static final int[][] TRI={{4,3,5},{3,6,5},{3,2,6},{2,7,6},
        {2,1,7},{1,8,7},{1,0,8},{0,9,8}};
    private static final int SAMPLES=12;
    private final float[][] original;
    private final Binding[] perimeter,markers;
    private BrowSurfaceLock(float[][] raw,Binding[] path,Binding[] markers){
        original=clonePoints(raw);perimeter=path;this.markers=markers;
    }
    static final class Projected {
        final float[][] perimeter,markers;
        Projected(float[][] p,float[][] m){perimeter=p;markers=m;}
    }
    static final class Binding {
        final int tri;final float a,b,c;
        Binding(int t,float a,float b,float c){tri=t;this.a=a;this.b=b;this.c=c;}
        float[] at(float[][] p){
            int[] id=TRI[tri];
            return new float[]{p[id[0]][0]*a+p[id[1]][0]*b+p[id[2]][0]*c,
                    p[id[0]][1]*a+p[id[1]][1]*b+p[id[2]][1]*c};
        }
    }
    private static float[][] clonePoints(float[][] points){
        float[][] q=new float[points.length][];for(int i=0;i<q.length;i++)q[i]=points[i].clone();return q;
    }
    private static boolean valid(float[][] p){
        if(p==null||p.length!=10)return false;
        for(float[] q:p)if(!VisagismMapping.valid(q))return false;
        return true;
    }
    private static float cross(float ax,float ay,float bx,float by){return ax*by-ay*bx;}
    private static float area(float[][] p,int[] t){
        float[] a=p[t[0]],b=p[t[1]],c=p[t[2]];
        return cross(b[0]-a[0],b[1]-a[1],c[0]-a[0],c[1]-a[1]);
    }
    private static boolean stableTriangle(float[][] p,int[] t){
        float d=Math.max(BrowTrackingPose.distance(p[t[0]],p[t[1]]),
            Math.max(BrowTrackingPose.distance(p[t[0]],p[t[2]]),BrowTrackingPose.distance(p[t[1]],p[t[2]])));
        return d>=1.5f&&Math.abs(area(p,t))>=.035f*d*d;
    }
    private static Binding bind(float[][] p,float[] q){
        Binding best=null;float bestCost=Float.POSITIVE_INFINITY;
        for(int n=0;n<TRI.length;n++){
            int[] t=TRI[n];if(!stableTriangle(p,t))continue;
            float[] a=p[t[0]],b=p[t[1]],c=p[t[2]];
            float det=area(p,t),dx=q[0]-a[0],dy=q[1]-a[1];
            float wb=cross(dx,dy,c[0]-a[0],c[1]-a[1])/det;
            float wc=cross(b[0]-a[0],b[1]-a[1],dx,dy)/det,wa=1-wb-wc;
            // Prefer interior points; allow limited extrapolation for a soft
            // cap and user-approved edge adjustments, never arbitrarily far.
            float outside=Math.max(0,-wa)+Math.max(0,-wb)+Math.max(0,-wc);
            float cost=outside+.001f*(wa*wa+wb*wb+wc*wc);
            if(outside<=.80f&&cost<bestCost){bestCost=cost;best=new Binding(n,wa,wb,wc);}
        }
        return best;
    }
    private static float[] cubic(float[] p,float t){
        float z=1-t;
        return new float[]{z*z*z*p[0]+3*z*z*t*p[2]+3*z*t*t*p[4]+t*t*t*p[6],
            z*z*z*p[1]+3*z*z*t*p[3]+3*z*t*t*p[5]+t*t*t*p[7]};
    }
    private static float[] toImage(BrowReference e,float[] uv){
        return new float[]{e.x+e.projectX(uv[0],uv[1]),e.y+e.projectY(uv[0],uv[1])};
    }
    private static boolean append(List<Binding> out,float[][] raw,BrowReference e,float[] cubic,boolean reverse){
        for(int j=0;j<=SAMPLES;j++){
            if(j==0&&!out.isEmpty())continue;
            Binding b=bind(raw,toImage(e,cubic(cubic,reverse?1-j/(float)SAMPLES:j/(float)SAMPLES)));
            if(b==null)return false;out.add(b);
        }
        return true;
    }
    static BrowSurfaceLock capture(float[][] raw,VisagismMapping.Side side,
                                   NaturalBrowContour curve,VisagismMapping.Plane plane){
        if(!valid(raw)||side==null||curve==null||plane==null)return null;
        List<Binding> path=new ArrayList<>();
        for(int i=0;i<4;i++)if(!append(path,raw,side.eye,curve.segment(i,true),false))return null;
        for(int i=3;i>=0;i--)if(!append(path,raw,side.eye,curve.segment(i,false),true))return null;
        if(!append(path,raw,side.eye,curve.headCap(),false))return null;
        float[][] points=new BrowConstruction.Points(side,curve,plane).six();
        Binding[] markers=new Binding[points.length];
        for(int i=0;i<points.length;i++)if((markers[i]=bind(raw,points[i]))==null)return null;
        BrowSurfaceLock lock=new BrowSurfaceLock(raw,path.toArray(new Binding[0]),markers);
        return lock.project(raw)==null?null:lock;
    }
    Projected project(float[][] raw){
        if(!valid(raw))return null;
        int flip=0;
        // Reject degeneracy, folds, or occlusion-like reversal in a subset of
        // triangles. Allow a consistent mirror only, never a local fold.
        for(int[] t:TRI){
            if(!stableTriangle(original,t)||!stableTriangle(raw,t))return null;
            int next=area(original,t)*area(raw,t)>0?1:-1;
            if(flip!=0&&flip!=next)return null;flip=next;
        }
        float[][] p=project(perimeter,raw),m=project(markers,raw);
        if(p==null||m==null)return null;
        // A collapsed outline is not an actionable overlay.
        float minX=Float.POSITIVE_INFINITY,maxX=-Float.MAX_VALUE,minY=Float.POSITIVE_INFINITY,maxY=-Float.MAX_VALUE;
        for(float[] q:p){minX=Math.min(minX,q[0]);maxX=Math.max(maxX,q[0]);minY=Math.min(minY,q[1]);maxY=Math.max(maxY,q[1]);}
        if(maxX-minX<5||maxY-minY<3)return null;
        return new Projected(p,m);
    }
    private static float[][] project(Binding[] bindings,float[][] raw){
        float[][] out=new float[bindings.length][];
        for(int i=0;i<out.length;i++){
            out[i]=bindings[i].at(raw);
            if(!VisagismMapping.valid(out[i]))return null;
        }
        return out;
    }
}
