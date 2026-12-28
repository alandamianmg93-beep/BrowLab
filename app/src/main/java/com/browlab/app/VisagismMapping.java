package com.browlab.app;

/**
 * Frontal 2-D cosmetic construction lines expressed in the local eye axes.
 * Anatomical references are independent of the contour and are not commands
 * to remove hair. Westmore-style medial/lateral guides and the lateral
 * limbus-to-canthus range are alternatives, not a universal beauty formula.
 */
final class VisagismMapping {
    interface Landmarks { float[] get(int index); }
    static final int[][] IRIS={{469,470,471,472},{474,475,476,477}};
    static final int[] IRIS_CENTER={468,473};

    static final class Side {
        final BrowReference eye;
        final float alaU, alaV, limbus, limbusV;
        final boolean irisUsable;
        Side(BrowReference e,float au,float av,float limbus,float limbusV,boolean irisUsable) {
            eye=e;alaU=au;alaV=av;this.limbus=limbus;this.limbusV=limbusV;this.irisUsable=irisUsable;
        }
        float headMin(){return Math.min(0,alaU);}
        float headMax(){return Math.max(0,alaU);}
        // A lateral target range, not a forced apex. Without trustworthy iris,
        // the outer canthus remains a real landmark; .75 is only a search prior.
        float archMin(){return irisUsable?limbus:.75f;}
        float archMax(){return 1f;}
        /** Intersection of the common face-vertical through an anatomical point
         * with a given local brow height. Avoids using differently tilted eyes
         * as two different definitions of facial vertical. */
        float verticalAt(Plane p,float u,float v,float targetV) {
            if(p==null)return u;
            float du=eye.u(p.vx,p.vy),dv=eye.v(p.vx,p.vy);
            if(!Float.isFinite(du)||!Float.isFinite(dv)||Math.abs(dv)<.6f/eye.length)return u;
            return u+du/dv*(targetV-v);
        }
        float headMin(Plane p,float v){return Math.min(verticalAt(p,0,0,v),verticalAt(p,alaU,alaV,v));}
        float headMax(Plane p,float v){return Math.max(verticalAt(p,0,0,v),verticalAt(p,alaU,alaV,v));}
        float archMin(Plane p,float v){return Math.min(verticalAt(p,irisUsable?limbus:.75f,irisUsable?limbusV:0,v),verticalAt(p,1,0,v));}
        float archMax(Plane p,float v){return Math.max(verticalAt(p,irisUsable?limbus:.75f,irisUsable?limbusV:0,v),verticalAt(p,1,0,v));}
        float tailAt(float v) {
            return alaU+(1-alaU)*(alaV-v)/alaV;
        }
        float[] point(float u,float v) {
            return new float[]{eye.x+eye.projectX(u,v),eye.y+eye.projectY(u,v)};
        }
    }

    static Side side(Landmarks l,int s) {
        if(l==null || s<0 || s>1) return null;
        float[] a=l.get(BrowReference.INNER[s]),b=l.get(BrowReference.OUTER[s]),
                n=l.get(BrowReference.ALA[s]);
        if(!valid(a)||!valid(b)||!valid(n)) return null;
        BrowReference e=new BrowReference(a[0],a[1],b[0],b[1]);
        if(!e.usable()) return null;
        float au=e.u(n[0]-e.x,n[1]-e.y), av=e.v(n[0]-e.x,n[1]-e.y);
        if(au<-.8f || au>.5f || av<.25f || av>2.1f) return null;
        float min=Float.POSITIVE_INFINITY,max=Float.NEGATIVE_INFINITY,maxV=Float.NaN;
        float[] center=l.get(IRIS_CENTER[s]);
        boolean measured=valid(center);
        for(int index:IRIS[s]) {
            float[] p=l.get(index);
            if(!valid(p)){measured=false;break;}
            float u=e.u(p[0]-e.x,p[1]-e.y);
            min=Math.min(min,u);
            if(u>max){max=u;maxV=e.v(p[0]-e.x,p[1]-e.y);}
        }
        if(measured) {
            float cu=e.u(center[0]-e.x,center[1]-e.y),cv=e.v(center[0]-e.x,center[1]-e.y);
            // Reject side gaze and foreshortened or malformed iris estimates.
            measured=cu>=.34f && cu<=.66f && Math.abs(cv)<.2f
                    && max-min>=.12f && max-min<=.49f && min<cu && max>cu
                    && max>=.55f && max<=.93f && Math.abs((max+min)*.5f-cu)<.08f;
        }
        return new Side(e,au,av,measured?max:Float.NaN,measured?maxV:Float.NaN,measured);
    }

    /** Roll-corrected interocular frame. Bilateral comparisons only in a
     * near-frontal, non-degenerate observation; this is a heuristic pose gate. */
    static final class Plane {
        final float ox,oy,hx,hy,vx,vy,span,aspect;
        Plane(float x,float y,float hx,float hy,float vx,float vy,float span,float aspect) {
            ox=x;oy=y;this.hx=hx;this.hy=hy;this.vx=vx;this.vy=vy;this.span=span;this.aspect=aspect;
        }
        float vertical(float[] p){return (p[0]-ox)*vx+(p[1]-oy)*vy;}
        float horizontal(float[] p){return (p[0]-ox)*hx+(p[1]-oy)*hy;}
        float[] point(float h,float v){return new float[]{ox+h*hx+v*vx,oy+h*hy+v*vy};}
    }

    static Plane plane(Landmarks l,Side a,Side b) {
        if(l==null||a==null||b==null) return null;
        float ratio=a.eye.length/b.eye.length;
        if(ratio<.77f||ratio>1.30f) return null;
        float ax=a.eye.x+a.eye.dx*.5f,ay=a.eye.y+a.eye.dy*.5f;
        float bx=b.eye.x+b.eye.dx*.5f,by=b.eye.y+b.eye.dy*.5f;
        float dx=bx-ax,dy=by-ay,span=(float)Math.hypot(dx,dy);
        if(span<1 || Math.abs(dx)<span*.65f) return null;
        float hx=dx/span,hy=dy/span,sign=Math.signum(dx),vx=-hy*sign,vy=hx*sign;
        float ox=(a.eye.x+b.eye.x)*.5f,oy=(a.eye.y+b.eye.y)*.5f;
        float[] nose=l.get(1);
        if(!valid(nose)||Math.abs((nose[0]-ox)*hx+(nose[1]-oy)*hy)>span*.13f) return null;
        float[] top=l.get(10),chin=l.get(152),cheekA=l.get(234),cheekB=l.get(454);
        float aspect=Float.NaN;
        if(valid(top)&&valid(chin)&&valid(cheekA)&&valid(cheekB)) {
            float height=Math.abs((chin[0]-top[0])*vx+(chin[1]-top[1])*vy);
            float width=Math.abs((cheekA[0]-cheekB[0])*hx+(cheekA[1]-cheekB[1])*hy);
            if(width>=span&&height/width>=.7f&&height/width<=2.1f) aspect=height/width;
        }
        return new Plane(ox,oy,hx,hy,vx,vy,span,aspect);
    }

    static float intervalDistance(float x,float lo,float hi) {
        return x<lo?lo-x:x>hi?x-hi:0;
    }
    static boolean valid(float[] x){return x!=null&&x.length>=2&&Float.isFinite(x[0])&&Float.isFinite(x[1]);}

    /** Exact extremum of the upper cubic in the requested plane. The eye
     * coordinate v alone does not measure height if the eye is tilted. */
    static float[] apex(NaturalBrowContour c) {return apex(c,null,null);}
    static float[] apex(NaturalBrowContour c,BrowReference eye,Plane plane) {
        float wu=0,wv=1;
        if(eye!=null&&plane!=null){
            wu=(eye.projectX(1,0)*plane.vx+eye.projectY(1,0)*plane.vy)/eye.length;
            wv=(eye.projectX(0,1)*plane.vx+eye.projectY(0,1)*plane.vy)/eye.length;
        }
        float[] best={c.u[0],c.center[0]-c.radius[0]};
        double min=wu*best[0]+wv*best[1];
        for(int i=0;i<4;i++){
            float[] p=c.segment(i,true);
            double[] h=new double[4];
            for(int j=0;j<4;j++)h[j]=wu*p[j*2]+wv*p[j*2+1];
            double a=-h[0]+3*h[1]-3*h[2]+h[3],b=3*h[0]-6*h[1]+3*h[2],d=3*(h[1]-h[0]);
            double[] candidates={0,1,Double.NaN,Double.NaN};
            double A=3*a,B=2*b,C=d;
            if(Math.abs(A)<1e-8){if(Math.abs(B)>1e-8)candidates[2]=-C/B;}
            else {
                double disc=B*B-4*A*C;
                if(disc>=0){double root=Math.sqrt(disc);candidates[2]=(-B+root)/(2*A);candidates[3]=(-B-root)/(2*A);}
            }
            for(double t:candidates){
                if(!Double.isFinite(t)||t<0||t>1)continue;
                double z=1-t;
                float u=(float)(z*z*z*p[0]+3*z*z*t*p[2]+3*z*t*t*p[4]+t*t*t*p[6]);
                float v=(float)(z*z*z*p[1]+3*z*z*t*p[3]+3*z*t*t*p[5]+t*t*t*p[7]);
                double height=wu*u+wv*v;
                if(height<min){min=height;best[0]=u;best[1]=v;}
            }
        }
        return best;
    }
    static float lift(NaturalBrowContour c) {
        return Math.max(0,Math.min(c.center[0]-c.radius[0],c.center[4])-apex(c)[1]);
    }
    static float lift(NaturalBrowContour c,Side side,Plane plane){
        if(side==null||plane==null)return lift(c);
        float[] high=apex(c,side.eye,plane);
        float head=plane.vertical(side.point(c.u[0],c.center[0]-c.radius[0]));
        float tail=plane.vertical(side.point(c.u[4],c.center[4]));
        return Math.max(0,Math.min(head,tail)-plane.vertical(side.point(high[0],high[1])))/side.eye.length;
    }
    static float width(NaturalBrowContour c) {
        return (c.radius[1]+c.radius[2]+c.radius[3])*2/3;
    }
}
